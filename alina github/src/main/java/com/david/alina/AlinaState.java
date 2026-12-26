package com.david.alina;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Память Алины: всё, что переживает выход из мира (включая инвентарь и голод). */
public class AlinaState extends SavedData {
    public static final int SLOTS = 36; // 0-8 хотбар

    public static class Memory {
        public boolean met;
        public boolean staying;
        public boolean downed;
        public int trust;
        public int food = 20;
        public float health = 20;
        public String lastEvent = "";
        public UUID entityId;
        public BlockPos home;
        public long lastThanks;
        public final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

        static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("met").forGetter(m -> m.met),
                Codec.BOOL.fieldOf("staying").forGetter(m -> m.staying),
                Codec.BOOL.optionalFieldOf("downed", false).forGetter(m -> m.downed),
                Codec.INT.fieldOf("trust").forGetter(m -> m.trust),
                Codec.INT.optionalFieldOf("food", 20).forGetter(m -> m.food),
                Codec.FLOAT.optionalFieldOf("health", 20F).forGetter(m -> m.health),
                Codec.STRING.fieldOf("lastEvent").forGetter(m -> m.lastEvent),
                UUIDUtil.CODEC.optionalFieldOf("entity").forGetter(m -> Optional.ofNullable(m.entityId)),
                BlockPos.CODEC.optionalFieldOf("home").forGetter(m -> Optional.ofNullable(m.home)),
                ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(m -> m.items)
        ).apply(i, Memory::load));

        private static Memory load(boolean met, boolean staying, boolean downed, int trust, int food, float health,
                                   String lastEvent, Optional<UUID> entity, Optional<BlockPos> home,
                                   List<ItemStack> items) {
            Memory m = new Memory();
            m.met = met;
            m.staying = staying;
            m.downed = downed;
            m.trust = trust;
            m.food = food;
            m.health = health;
            m.lastEvent = lastEvent;
            m.entityId = entity.orElse(null);
            m.home = home.orElse(null);
            for (int s = 0; s < Math.min(SLOTS, items.size()); s++) m.items.set(s, items.get(s));
            return m;
        }

        /** Кладёт предмет в инвентарь, что не влезло остаётся в stack. */
        public void add(ItemStack stack) {
            for (ItemStack slot : items) {
                if (stack.isEmpty()) return;
                if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, stack)) {
                    int move = Math.min(stack.getCount(), slot.getMaxStackSize() - slot.getCount());
                    if (move > 0) {
                        slot.grow(move);
                        stack.shrink(move);
                    }
                }
            }
            for (int s = 0; s < SLOTS && !stack.isEmpty(); s++) {
                if (items.get(s).isEmpty()) items.set(s, stack.split(stack.getMaxStackSize()));
            }
        }
    }

    private static final Codec<AlinaState> CODEC =
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Memory.CODEC).xmap(AlinaState::new, s -> s.players);

    private static final SavedDataType<AlinaState> TYPE =
            new SavedDataType<>("alina", AlinaState::new, CODEC, null);

    private final Map<UUID, Memory> players = new HashMap<>();

    public AlinaState() {
    }

    private AlinaState(Map<UUID, Memory> loaded) {
        players.putAll(loaded);
    }

    public Memory of(UUID player) {
        return players.computeIfAbsent(player, id -> new Memory());
    }

    public static AlinaState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }
}
