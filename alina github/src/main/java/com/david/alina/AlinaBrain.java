package com.david.alina;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class AlinaBrain {
    private static final Map<UUID, Integer> GREET = new HashMap<>();
    private static final Map<UUID, Integer> MISSING = new HashMap<>();

    static void say(ServerPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    static void onJoin(ServerPlayer player) {
        GREET.put(player.getUUID(), 60); // 3 секунды, чтобы мир прогрузился
        MISSING.put(player.getUUID(), 0);
    }

    static AlinaEntity find(MinecraftServer server, UUID id) {
        if (id == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof AlinaEntity a && a.isAlive()) return a;
        }
        return null;
    }

    static void tick(MinecraftServer server) {
        AlinaState state = AlinaState.get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            UUID id = player.getUUID();
            AlinaState.Memory m = state.of(id);
            AlinaEntity alina = find(server, m.entityId);

            if (alina == null) {
                // первый раз спавним сразу, потом ждём 5 секунд: вдруг ещё грузится
                int missing = MISSING.merge(id, 1, Integer::sum);
                if (!m.met && m.entityId == null || !m.staying && missing > 100) {
                    spawn(player, m, state);
                    MISSING.put(id, 0);
                }
            } else {
                MISSING.put(id, 0);
                boolean far = alina.level() != player.level() || alina.distanceToSqr(player) > 24 * 24;
                if (!m.staying && far && (player.onGround() || player.isInWater())) {
                    if (alina.level() == player.level()) {
                        alina.teleportTo(player.getX(), player.getY(), player.getZ());
                        alina.getNavigation().stop();
                    } else {
                        alina.discard();
                        spawn(player, m, state);
                    }
                }
                if (server.getTickCount() % 1200 == 0 && alina.level() == player.level()
                        && alina.distanceToSqr(player) < 16 * 16) {
                    addTrust(player, m, state, 1);
                }
            }

            Integer wait = GREET.get(id);
            if (wait != null) {
                if (wait > 0) GREET.put(id, wait - 1);
                else {
                    GREET.remove(id);
                    greet(player, m, state);
                }
            }
        }
    }

    private static void spawn(ServerPlayer player, AlinaState.Memory m, AlinaState state) {
        ServerLevel level = player.level();
        AlinaEntity alina = AlinaMod.ALINA.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (alina == null) return;
        alina.setOwner(player.getUUID());
        alina.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
        alina.setCustomName(Component.literal("Alina"));
        alina.setCustomNameVisible(true);
        m.entityId = alina.getUUID();
        state.setDirty();
        level.addFreshEntity(alina);
    }

    private static void greet(ServerPlayer player, AlinaState.Memory m, AlinaState state) {
        if (!m.met) {
            say(player, "Привет " + player.getGameProfile().name()
                    + " я Алина... я пока что не знаю ничего об этом мире но я буду всё изучать) приятно познакомиться");
            m.met = true;
            state.setDirty();
            return;
        }
        say(player, Lines.pick(Lines.BACK, m.trust));
        if (m.lastEvent.equals("death")) say(player, Lines.pick(Lines.AFTER_DEATH, m.trust));
        if (m.lastEvent.equals("fight")) say(player, Lines.pick(Lines.AFTER_FIGHT, m.trust));
    }

    private static void addTrust(ServerPlayer player, AlinaState.Memory m, AlinaState state, int amount) {
        int before = Lines.stage(m.trust);
        m.trust += amount;
        state.setDirty();
        int after = Lines.stage(m.trust);
        if (after > before) say(player, Lines.LEVEL_UP[after - 1]);
    }

    static void onChat(ServerPlayer player, String raw) {
        String text = raw.toLowerCase().replace('ё', 'е');
        AlinaState state = AlinaState.get(player.level().getServer());
        AlinaState.Memory m = state.of(player.getUUID());
        AlinaEntity alina = find(player.level().getServer(), m.entityId);

        if (text.contains("стой тут")) {
            if (alina == null) return;
            m.staying = true;
            alina.getNavigation().stop();
            say(player, Lines.pick(Lines.STAY, m.trust));
        } else if (text.contains("пойдем со мной")) {
            m.staying = false;
            say(player, Lines.pick(Lines.FOLLOW, m.trust));
        } else if (text.contains("посмотри туда")) {
            if (alina == null || alina.level() != player.level()) return;
            alina.lookWhere(player.pick(40, 1.0F, false).getLocation());
            say(player, Lines.pick(Lines.LOOK, m.trust));
        } else {
            return;
        }
        state.setDirty();
    }

    static void onDeath(LivingEntity dead, DamageSource source) {
        if (dead instanceof ServerPlayer player) {
            AlinaState state = AlinaState.get(player.level().getServer());
            AlinaState.Memory m = state.of(player.getUUID());
            m.lastEvent = "death";
            state.setDirty();
            say(player, Lines.pick(Lines.DEATH, m.trust));
            return;
        }
        Entity killer = source.getEntity();
        if (dead instanceof Enemy && killer instanceof ServerPlayer player) {
            AlinaState state = AlinaState.get(player.level().getServer());
            AlinaState.Memory m = state.of(player.getUUID());
            AlinaEntity alina = find(player.level().getServer(), m.entityId);
            if (alina != null && alina.level() == player.level() && alina.distanceToSqr(player) < 16 * 16) {
                m.lastEvent = "fight";
                addTrust(player, m, state, 3);
            }
        }
    }
}
