package com.david.alina;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.UUID;

public class AlinaEntity extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> SITTING =
            SynchedEntityData.defineId(AlinaEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> TRUST =
            SynchedEntityData.defineId(AlinaEntity.class, EntityDataSerializers.INT);

    private enum Phase { CALM, FLEE, TO_CORNER, REST }

    private Phase phase = Phase.CALM;
    private int phaseTicks;
    private int sinceHit = 1000;
    private Entity attacker;
    private BlockPos corner;
    private boolean manualSit;
    private int danceTicks;
    private UUID owner;
    private Vec3 lookPoint;
    private int lookTicks;

    public AlinaEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new FollowGoal());
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SITTING, false);
        builder.define(TRUST, 0);
    }

    public boolean isSitting() {
        return entityData.get(SITTING);
    }

    /** Привязанность, видна и на клиенте (для меню). */
    public int getTrust() {
        return entityData.get(TRUST);
    }

    public boolean isBusy() {
        return phase != Phase.CALM;
    }

    /** Встать и забыть про страх и танцы. */
    public void release() {
        phase = Phase.CALM;
        manualSit = false;
        danceTicks = 0;
        lookTicks = 0;
        entityData.set(SITTING, false);
        getNavigation().stop();
    }

    public void sit() {
        manualSit = true;
    }

    public void dance() {
        danceTicks = 80;
    }

    private void say(String[][] lines) {
        ServerPlayer p = ownerPlayer();
        if (p != null) AlinaBrain.say(p, Lines.pick(lines, AlinaState.get(p.level().getServer()).of(owner).trust));
    }

    private void startle(Entity threat) {
        attacker = threat;
        if (phase == Phase.FLEE) return;
        release();
        phase = Phase.FLEE;
        say(threat.getUUID().equals(owner) ? Lines.OUCH : Lines.SCARED);
    }

    private void survive(ServerLevel level) {
        sinceHit++;
        if (tickCount % 40 == 0 && phase != Phase.FLEE && getHealth() < getMaxHealth()) heal(1);

        if (tickCount % 10 == 0) {
            var close = level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(5),
                    m -> m.isAlive() && hasLineOfSight(m));
            if (!close.isEmpty()) startle(close.get(0));
        }

        if (phase == Phase.FLEE) {
            if (tickCount % 10 != 0) return;
            var monsters = level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(10), Entity::isAlive);
            if (monsters.isEmpty() && sinceHit > 100) {
                goToCorner(level);
                return;
            }
            Entity threat = monsters.isEmpty() ? attacker : monsters.get(0);
            if (threat != null && (getNavigation().isDone() || tickCount % 30 == 0)) runFrom(level, threat);
        } else if (phase == Phase.TO_CORNER) {
            boolean arrived = distanceToSqr(Vec3.atBottomCenterOf(corner)) < 1.5;
            if (arrived || --phaseTicks <= 0 || getNavigation().isDone()) rest();
        } else if (phase == Phase.REST) {
            getNavigation().stop();
            if (--phaseTicks <= 0) {
                phase = Phase.CALM;
                say(Lines.RECOVERED);
            }
        }
    }

    private void runFrom(ServerLevel level, Entity threat) {
        Vec3 best = null;
        for (int i = 0; i < 10; i++) {
            Vec3 pos = DefaultRandomPos.getPosAway(this, 16, 7, threat.position());
            if (pos == null) continue;
            if (best == null) best = pos;
            // прячемся: точка, которую обидчик не видит
            HitResult hit = level.clip(new ClipContext(threat.getEyePosition(), pos.add(0, 1.4, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() == HitResult.Type.BLOCK) {
                best = pos;
                break;
            }
        }
        if (best != null) getNavigation().moveTo(best.x, best.y, best.z, 1.5);
    }

    private boolean solid(BlockPos pos) {
        return !level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
    }

    private boolean isCorner(BlockPos pos) {
        if (solid(pos) || solid(pos.above()) || !solid(pos.below())) return false;
        return (solid(pos.relative(Direction.NORTH)) || solid(pos.relative(Direction.SOUTH)))
                && (solid(pos.relative(Direction.WEST)) || solid(pos.relative(Direction.EAST)));
    }

    private void goToCorner(ServerLevel level) {
        BlockPos me = blockPosition();
        corner = null;
        for (BlockPos pos : BlockPos.betweenClosed(me.offset(-8, -2, -8), me.offset(8, 2, 8))) {
            if (isCorner(pos) && (corner == null || pos.distSqr(me) < corner.distSqr(me))) corner = pos.immutable();
        }
        if (corner != null && getNavigation().moveTo(corner.getX() + 0.5, corner.getY(), corner.getZ() + 0.5, 1.1)) {
            phase = Phase.TO_CORNER;
            phaseTicks = 200;
        } else {
            rest(); // угла рядом нет, садимся где стоим
        }
    }

    private void rest() {
        phase = Phase.REST;
        phaseTicks = 200; // 10 секунд
        getNavigation().stop();
        say(Lines.CORNER);
    }

    public void setOwner(UUID id) {
        owner = id;
    }

    public void lookWhere(Vec3 point) {
        lookPoint = point;
        lookTicks = 100;
        getNavigation().stop();
    }

    private ServerPlayer ownerPlayer() {
        if (owner == null || !(level() instanceof ServerLevel server)) return null;
        return server.getServer().getPlayerList().getPlayer(owner);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        survive(level);
        entityData.set(SITTING, manualSit);
        setPose(phase == Phase.REST ? Pose.CROUCHING : Pose.STANDING);
        if (owner != null && tickCount % 10 == 0) {
            entityData.set(TRUST, AlinaState.get(level.getServer()).of(owner).trust);
        }
        if (danceTicks > 0) {
            danceTicks--;
            setYRot(getYRot() + 30);
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
            if (danceTicks % 12 == 0 && onGround()) getJumpControl().jump();
        }
        if (lookTicks > 0) {
            lookTicks--;
            getLookControl().setLookAt(lookPoint.x, lookPoint.y, lookPoint.z);
        }
    }

    @Override
    public void tick() {
        super.tick();
        // защита от клонов: живёт только та, что записана в памяти
        if (level() instanceof ServerLevel server && owner != null) {
            UUID current = AlinaState.get(server.getServer()).of(owner).entityId;
            if (!getUUID().equals(current)) discard();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
        Entity by = source.getEntity();
        if (by != null && by != this) {
            sinceHit = 0;
            startle(by);
        }
        float allowed = Math.min(amount, getHealth() - 1); // умереть не может, остаётся на 1 хп
        return allowed > 0 && super.hurtServer(level, source, allowed);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (owner != null) output.store("Owner", UUIDUtil.CODEC, owner);
        output.putBoolean("Sit", manualSit);
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        input.read("Owner", UUIDUtil.CODEC).ifPresent(id -> owner = id);
        manualSit = input.getBooleanOr("Sit", false);
    }

    private class FollowGoal extends Goal {
        FollowGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean wants(double minDistance) {
            ServerPlayer p = ownerPlayer();
            return p != null && p.level() == level() && lookTicks == 0
                    && !isBusy() && !manualSit && danceTicks == 0
                    && !AlinaState.get(p.level().getServer()).of(owner).staying
                    && distanceToSqr(p) > minDistance * minDistance;
        }

        @Override
        public boolean canUse() {
            return wants(4);
        }

        @Override
        public boolean canContinueToUse() {
            return wants(2.5);
        }

        @Override
        public void tick() {
            ServerPlayer p = ownerPlayer();
            if (p != null && tickCount % 5 == 0) getNavigation().moveTo(p, 1.25);
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }
    }
}
