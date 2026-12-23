package com.david.alina;

import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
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
        // пока боя нет, Алина неуязвима (кроме /kill и пустоты)
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, amount);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (owner != null) output.store("Owner", UUIDUtil.CODEC, owner);
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        input.read("Owner", UUIDUtil.CODEC).ifPresent(id -> owner = id);
    }

    private class FollowGoal extends Goal {
        FollowGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean wants(double minDistance) {
            ServerPlayer p = ownerPlayer();
            return p != null && p.level() == level() && lookTicks == 0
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
