package com.david.alina;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Память Алины. Сохраняется вместе с миром. */
public class AlinaState extends SavedData {
    public static class Memory {
        public boolean met;
        public boolean staying;
        public int trust;
        public String lastEvent = "";
        public UUID entityId;
        public BlockPos home;
        public long lastThanks;

        static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("met").forGetter(m -> m.met),
                Codec.BOOL.fieldOf("staying").forGetter(m -> m.staying),
                Codec.INT.fieldOf("trust").forGetter(m -> m.trust),
                Codec.STRING.fieldOf("lastEvent").forGetter(m -> m.lastEvent),
                UUIDUtil.CODEC.optionalFieldOf("entity").forGetter(m -> Optional.ofNullable(m.entityId)),
                BlockPos.CODEC.optionalFieldOf("home").forGetter(m -> Optional.ofNullable(m.home))
        ).apply(i, Memory::load));

        private static Memory load(boolean met, boolean staying, int trust, String lastEvent, Optional<UUID> entity, Optional<BlockPos> home) {
            Memory m = new Memory();
            m.met = met;
            m.staying = staying;
            m.trust = trust;
            m.lastEvent = lastEvent;
            m.entityId = entity.orElse(null);
            m.home = home.orElse(null);
            return m;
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
