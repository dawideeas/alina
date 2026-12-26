package com.david.alina;

import java.util.List;
import java.util.Comparator;
import java.util.ArrayList;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    private static final EntityDataAccessor<Boolean> DOWNED =
            SynchedEntityData.defineId(AlinaEntity.class, EntityDataSerializers.BOOLEAN);
    // скорости подобраны под игрока: шаг и спринт
    private static final double WALK = 1.05;
    private static final double RUN = 0.92; // спринт сам добавляет 30%

    private boolean downed;
    private int reviveTicks;
    private int lastRevive;
    private float exhaustion;
    private int holdTicks;
    private ItemStack eating = ItemStack.EMPTY;
    private ItemStack returning = ItemStack.EMPTY;
    private int lastBehind = -1000;
    private boolean hitByOwner;
    private boolean sulking;
    private long lastOwnerHit = -100000;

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
        builder.define(DOWNED, false);
    }

    public boolean isSitting() {
        return entityData.get(SITTING);
    }

    /** Привязанность, видна и на клиенте (для меню). */
    public int getTrust() {
        return entityData.get(TRUST);
    }

    public boolean isDowned() {
        return entityData.get(DOWNED);
    }

    private AlinaState.Memory memory() {
        return AlinaState.get(((ServerLevel) level()).getServer()).of(owner);
    }

    private void dirty() {
        AlinaState.get(((ServerLevel) level()).getServer()).setDirty();
    }

    /** Идти или бежать, как игрок. */
    public void go(double x, double y, double z, boolean run) {
        setSprinting(run && !isInWater());
        getNavigation().moveTo(x, y, z, isSprinting() ? RUN : WALK);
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
        boolean byOwner = threat.getUUID().equals(owner);
        if (byOwner) hitByOwner = true;
        if (phase == Phase.FLEE) return;
        release();
        phase = Phase.FLEE;
        say(byOwner ? Lines.OUCH : Lines.SCARED);
    }

    private void survive(ServerLevel level) {
        sinceHit++;
        if (tickCount % 10 == 0) {
            var close = level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(8),
                    m -> m.isAlive() && hasLineOfSight(m));
            if (!close.isEmpty()) startle(close.get(0));
        }

        if (phase == Phase.FLEE) {
            if (tickCount % 5 != 0) return;
            var monsters = level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(12), Entity::isAlive);
            monsters.sort(Comparator.comparingDouble(x -> distanceToSqr(x))); // самый близкий первым
            if (monsters.isEmpty() && sinceHit > 100) {
                goToCorner(level);
                return;
            }
            Entity threat = monsters.isEmpty() ? attacker : monsters.get(0);
            if (threat != null && (getNavigation().isDone() || tickCount % 15 == 0)) runFrom(level, threat);
        } else if (phase == Phase.TO_CORNER) {
            boolean arrived = distanceToSqr(Vec3.atBottomCenterOf(corner)) < 1.5;
            if (arrived || --phaseTicks <= 0 || getNavigation().isDone()) rest();
        } else if (phase == Phase.REST) {
            getNavigation().stop();
            if (--phaseTicks <= 0) {
                phase = Phase.CALM;
                say(hitByOwner && !sulking ? Lines.FORGIVE : Lines.RECOVERED);
                hitByOwner = false;
            }
        }
    }

    /** Ищет точку подальше от угрозы, до которой реально дойти, не пробегая мимо неё. */
    private void runFrom(ServerLevel level, Entity threat) {
        Vec3 from = threat.position();
        double now = position().distanceTo(from);
        List<Vec3> spots = new ArrayList<>();
        for (int a = 0; a < 16; a++) {
            double angle = Math.PI * 2 * a / 16;
            for (int r : new int[]{12, 6}) {
                BlockPos ground = ground(BlockPos.containing(getX() + Math.cos(angle) * r, getY(), getZ() + Math.sin(angle) * r));
                if (ground == null) continue;
                Vec3 spot = Vec3.atBottomCenterOf(ground);
                if (spot.distanceTo(from) > now + 3) spots.add(spot);
            }
        }
        spots.sort(Comparator.comparingDouble((Vec3 v) -> v.distanceTo(from)).reversed());
        for (int i = 0; i < Math.min(8, spots.size()); i++) {
            Vec3 spot = spots.get(i);
            Path path = getNavigation().createPath(BlockPos.containing(spot), 0);
            if (path != null && path.canReach() && !passesNear(path, from, Math.min(2.5, now - 0.5))) {
                go(spot.x, spot.y, spot.z, true);
                return;
            }
        }
        hideBehindOwner(threat);
    }

    private static boolean passesNear(Path path, Vec3 point, double distance) {
        for (int i = 0; i < path.getNodeCount(); i++) {
            if (Vec3.atBottomCenterOf(path.getNodePos(i)).distanceTo(point) < distance) return true;
        }
        return false;
    }

    private BlockPos ground(BlockPos start) {
        for (int dy = 3; dy >= -4; dy--) {
            BlockPos p = start.above(dy);
            if (!solid(p) && !solid(p.above()) && solid(p.below()) && level().getFluidState(p).isEmpty()) return p;
        }
        return null;
    }

    /** Бежать некуда: встаёт так, чтобы игрок был между ней и угрозой. */
    private void hideBehindOwner(Entity threat) {
        ServerPlayer p = ownerPlayer();
        if (p == null || p.level() != level() || !p.isAlive() || p == threat) return;
        Vec3 away = p.position().subtract(threat.position()).multiply(1, 0, 1).normalize();
        Vec3 spot = p.position().add(away.scale(1.5));
        go(spot.x, spot.y, spot.z, true);
        if (tickCount - lastBehind > 200) {
            lastBehind = tickCount;
            say(Lines.BEHIND);
        }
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
        setSprinting(false);
        if (corner != null && getNavigation().moveTo(corner.getX() + 0.5, corner.getY(), corner.getZ() + 0.5, WALK)) {
            phase = Phase.TO_CORNER;
            phaseTicks = 200;
        } else {
            rest(); // угла рядом нет, садимся где стоим
        }
    }

    private void rest() {
        phase = Phase.REST;
        sulking = false;
        phaseTicks = 100; // 5 секунд
        if (hitByOwner) {
            long now = level().getGameTime();
            if (now - lastOwnerHit < 2400) { // второй раз за 2 минуты
                sulking = true;
                phaseTicks = 300;
            }
            lastOwnerHit = now;
        }
        setSprinting(false);
        getNavigation().stop();
        say(sulking ? Lines.SULK : Lines.CORNER);
    }

    // ---------- смерть и воскрешение ----------

    private void goDown() {
        release();
        downed = true;
        entityData.set(DOWNED, true);
        setPose(Pose.STANDING);
        setSprinting(false);
        setHealth(1);
        clearFire();
        hitByOwner = false;
        AlinaState.Memory m = memory();
        m.downed = true;
        m.staying = true;
        m.health = 0;
        dirty();
        ServerPlayer p = ownerPlayer();
        if (p != null) {
            BlockPos at = blockPosition();
            p.sendSystemMessage(Component.literal("Alina умерла... (" + at.getX() + " " + at.getY() + " " + at.getZ() + ")"));
        }
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isDowned()) return super.mobInteract(player, hand);
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!(level() instanceof ServerLevel)) return InteractionResult.SUCCESS;
        if (!player.getUUID().equals(owner)) return InteractionResult.PASS;

        // пока ПКМ зажат, клик повторяется каждые 4 тика
        int gap = tickCount - lastRevive;
        reviveTicks = gap <= 8 ? reviveTicks + gap : 4;
        lastRevive = tickCount;
        int filled = Math.min(10, reviveTicks / 8);
        player.displayClientMessage(Component.literal(
                "Поднимаешь Алину " + "■".repeat(filled) + "□".repeat(10 - filled)), true);
        if (reviveTicks >= 80) revive(player);
        return InteractionResult.SUCCESS;
    }

    private void revive(Player player) {
        reviveTicks = 0;
        downed = false;
        entityData.set(DOWNED, false);
        teleportTo(player.getX(), player.getY(), player.getZ());
        setHealth(10);
        AlinaState.Memory m = memory();
        m.downed = false;
        m.staying = false;
        m.health = 10;
        m.food = Math.max(m.food, 10);
        dirty();
        say(Lines.REVIVED);
    }

    // ---------- голод, вещи, бег ----------

    private void hold(ItemStack stack, int ticks) {
        setItemSlot(EquipmentSlot.MAINHAND, stack.copyWithCount(1));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        holdTicks = ticks;
    }

    private void hunger(ServerLevel level, AlinaState.Memory m) {
        if (isSprinting() && getDeltaMovement().horizontalDistanceSqr() > 0.005) exhaustion += 0.028F;
        if (exhaustion >= 4) {
            exhaustion -= 4;
            m.food = Math.max(0, m.food - 1);
            if (m.food == 6) say(Lines.HUNGRY);
        }
        Difficulty difficulty = level.getDifficulty();
        if (difficulty == Difficulty.PEACEFUL && tickCount % 20 == 0 && m.food < 20) m.food++;
        if (tickCount % 80 == 0) {
            if (m.food >= 18 && getHealth() < getMaxHealth()) {
                heal(1);
                exhaustion += 3;
            } else if (m.food == 0) {
                float floor = difficulty == Difficulty.HARD ? 0 : difficulty == Difficulty.NORMAL ? 1 : 10;
                if (getHealth() > floor) hurtServer(level, damageSources().starve(), 1);
            }
        }
    }

    private static boolean edible(ItemStack stack) {
        return stack.has(DataComponents.FOOD) && !stack.is(Items.ROTTEN_FLESH) && !stack.is(Items.SPIDER_EYE)
                && !stack.is(Items.POISONOUS_POTATO) && !stack.is(Items.PUFFERFISH) && !stack.is(Items.CHORUS_FRUIT);
    }

    private void eat(AlinaState.Memory m) {
        if (!eating.isEmpty()) {
            if (holdTicks > 0) return;
            for (ItemStack slot : m.items) {
                if (ItemStack.isSameItem(slot, eating)) {
                    FoodProperties food = slot.get(DataComponents.FOOD);
                    if (food != null) m.food = Math.min(20, m.food + food.nutrition());
                    slot.shrink(1);
                    dirty();
                    break;
                }
            }
            eating = ItemStack.EMPTY;
        } else if (m.food <= 14 && phase == Phase.CALM && holdTicks == 0 && tickCount % 40 == 0) {
            for (ItemStack slot : m.items) {
                if (edible(slot)) {
                    eating = slot.copyWithCount(1);
                    hold(eating, 32);
                    break;
                }
            }
        }
    }

    /** Подбирает только то, что выбросил хозяин, чтобы не воровать лут. */
    private void pickUp(ServerLevel level, AlinaState.Memory m) {
        if (tickCount % 5 != 0 || phase != Phase.CALM || !returning.isEmpty()) return;
        var drops = level.getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(8, 3, 8),
                e -> e.isAlive() && e.getOwner() != null && e.getOwner().getUUID().equals(owner));
        for (ItemEntity drop : drops) {
            if (drop.hasPickUpDelay()) continue;
            if (distanceToSqr(drop) > 4) {
                if (!manualSit && !m.staying) go(drop.getX(), drop.getY(), drop.getZ(), false);
                return;
            }
            ItemStack stack = drop.getItem().copy();
            ItemStack shown = stack.copyWithCount(1);
            int before = stack.getCount();
            m.add(stack);
            if (stack.getCount() == before) continue; // инвентарь полон
            take(drop, before - stack.getCount());
            if (stack.isEmpty()) drop.discard();
            else drop.setItem(stack);
            dirty();
            eating = ItemStack.EMPTY;
            String[][] refusal = refusal(shown);
            if (refusal != null) returning = shown;
            hold(shown, refusal != null ? 50 : 80);
            react(shown, refusal);
            return;
        }
    }

    /** Реплика для оружия и инструментов, для остального null. */
    private static String[][] refusal(ItemStack stack) {
        if (stack.is(ItemTags.SWORDS)) return Lines.GOT_SWORD;
        if (stack.is(ItemTags.PICKAXES)) return Lines.GOT_PICKAXE;
        if (stack.is(ItemTags.AXES)) return Lines.GOT_AXE;
        if (stack.is(ItemTags.SHOVELS)) return Lines.GOT_SHOVEL;
        if (stack.is(ItemTags.HOES)) return Lines.GOT_HOE;
        if (stack.is(Items.BOW)) return Lines.GOT_BOW;
        if (stack.is(Items.CROSSBOW)) return Lines.GOT_CROSSBOW;
        if (stack.is(Items.TRIDENT)) return Lines.GOT_TRIDENT;
        if (stack.is(Items.MACE)) return Lines.GOT_MACE;
        if (stack.is(Items.SHIELD)) return Lines.GOT_SHIELD;
        if (stack.is(Items.SHEARS)) return Lines.GOT_SHEARS;
        if (stack.is(Items.FISHING_ROD)) return Lines.GOT_ROD;
        if (stack.is(Items.FLINT_AND_STEEL)) return Lines.GOT_FLINT;
        if (stack.is(ItemTags.SPEARS)) return Lines.GOT_SPEAR;
        return null;
    }

    private void react(ItemStack stack, String[][] refusal) {
        ServerPlayer p = ownerPlayer();
        if (p == null) return;
        String[][] set = refusal != null ? refusal : edible(stack) ? Lines.GOT_FOOD : Lines.GOT_ITEM;
        AlinaBrain.sayNamed(p, Lines.pick(set, memory().trust), stack.getHoverName());
    }

    private void giveBackTool(AlinaState.Memory m) {
        if (returning.isEmpty() || holdTicks > 0) return;
        ServerPlayer p = ownerPlayer();
        if (p == null) return;
        for (int s = 0; s < AlinaState.SLOTS; s++) {
            if (ItemStack.isSameItemSameComponents(m.items.get(s), returning)) {
                ItemStack stack = m.items.get(s);
                m.items.set(s, ItemStack.EMPTY);
                AlinaBrain.toss(p, this, stack);
                dirty();
                break;
            }
        }
        returning = ItemStack.EMPTY;
    }

    /** Злые мобы видят в ней цель, как в игроке. */
    private void attractMonsters(ServerLevel level) {
        if (tickCount % 20 != 0) return;
        for (Monster mob : level.getEntitiesOfClass(Monster.class, getBoundingBox().inflate(16),
                e -> e.isAlive() && !(e instanceof NeutralMob))) {
            if (mob.getTarget() == null && mob.hasLineOfSight(this)) mob.setTarget(this);
        }
    }

    private void sprintJump() {
        if (getNavigation().isDone()) {
            setSprinting(false);
        } else if (isSprinting() && onGround() && !solid(blockPosition().above(2))) {
            getJumpControl().jump();
            exhaustion += 0.2F;
        }
    }

    private void live(ServerLevel level) {
        if (owner == null) return;
        AlinaState.Memory m = memory();
        if (holdTicks > 0) holdTicks--;
        if (holdTicks == 0 && !getMainHandItem().isEmpty()) setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hunger(level, m);
        if (downed) return;
        giveBackTool(m);
        eat(m);
        pickUp(level, m);
        attractMonsters(level);
        sprintJump();
        if (tickCount % 10 == 0) {
            m.health = getHealth();
            dirty();
        }
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        // лежит: хитбокс низкий и широкий, накрывает тело в любую сторону
        return isDowned() ? EntityDimensions.fixed(1.8F, 0.4F) : super.getDefaultDimensions(pose);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DOWNED.equals(key)) refreshDimensions();
    }

    @Override
    public boolean isPushable() {
        return !isDowned() && super.isPushable();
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
        if (downed) {
            getNavigation().stop();
            setSprinting(false);
            return;
        }
        survive(level);
        live(level);
        if (downed) return;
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
        if (downed) return false;
        Entity by = source.getEntity();
        if (by != null && by != this) {
            sinceHit = 0;
            startle(by);
        }
        if (amount >= getHealth() && owner != null) {
            goDown();
            return true;
        }
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && owner != null) {
            memory().health = getHealth();
            exhaustion += 0.1F;
        }
        return hurt;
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
        output.putBoolean("Downed", downed);
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        input.read("Owner", UUIDUtil.CODEC).ifPresent(id -> owner = id);
        manualSit = input.getBooleanOr("Sit", false);
        downed = input.getBooleanOr("Downed", false);
        entityData.set(DOWNED, downed);
    }

    private class FollowGoal extends Goal {
        FollowGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean wants(double minDistance) {
            ServerPlayer p = ownerPlayer();
            return p != null && p.level() == level() && lookTicks == 0
                    && !isBusy() && !manualSit && !downed && danceTicks == 0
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
            if (p != null && tickCount % 4 < 2) {
                // далеко и не голодная: бежит с прыжками
                boolean run = distanceToSqr(p) > (isSprinting() ? 16 : 36) && memory().food > 6;
                go(p.getX(), p.getY(), p.getZ(), run);
            }
        }

        @Override
        public void stop() {
            setSprinting(false);
            getNavigation().stop();
        }
    }
}
