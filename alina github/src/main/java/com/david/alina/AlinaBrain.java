package com.david.alina;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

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
                if (!m.downed && (!m.met && m.entityId == null || !m.staying && missing > 100)) {
                    spawn(player, m, state);
                    MISSING.put(id, 0);
                }
            } else {
                MISSING.put(id, 0);
                boolean far = !m.downed && !alina.isBusy() && (alina.level() != player.level() || alina.distanceToSqr(player) > 24 * 24);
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
        alina.setHealth(m.health > 0 ? m.health : 20);
        m.entityId = alina.getUUID();
        state.setDirty();
        level.addFreshEntity(alina);
    }

    private static void greet(ServerPlayer player, AlinaState.Memory m, AlinaState state) {
        if (!m.met) {
            say(player, String.format(Lines.any(Lines.INTRO), player.getGameProfile().name()));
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

    private static boolean has(String text, String... phrases) {
        for (String p : phrases) {
            if (text.contains(" " + p + " ")) return true;
        }
        return false;
    }

    static void onChat(ServerPlayer player, String raw) {
        String text = " " + raw.toLowerCase().replace('ё', 'е').replaceAll("[^\\p{L}\\p{Nd}]+", " ").trim() + " ";
        AlinaState state = AlinaState.get(player.level().getServer());
        AlinaState.Memory m = state.of(player.getUUID());
        AlinaEntity alina = find(player.level().getServer(), m.entityId);
        boolean near = alina != null && alina.level() == player.level();
        int t = m.trust;
        if (m.downed) {
            if (has(text, "пойдем со мной", "иди за мной", "стой тут", "иди сюда", "как ты")) {
                player.sendSystemMessage(Component.literal("Alina мертва. Подойди, зажми шифт и держи ПКМ."));
            }
            return;
        }

        if (has(text, "пойдем со мной", "иди за мной", "пошли со мной")) {
            m.staying = false;
            if (alina != null) alina.release();
            say(player, Lines.pick(Lines.FOLLOW, t));
        } else if (has(text, "запомни дом", "это наш дом")) {
            m.home = player.blockPosition();
            say(player, Lines.pick(Lines.SET_HOME, t));
        } else if (has(text, "где дом", "где наш дом")) {
            if (m.home == null) {
                say(player, Lines.pick(Lines.NO_HOME, t));
            } else {
                if (near) alina.lookWhere(Vec3.atCenterOf(m.home));
                say(player, String.format(Lines.pick(Lines.HOME, t),
                        "X " + m.home.getX() + ", Y " + m.home.getY() + ", Z " + m.home.getZ()));
            }
        } else if (has(text, "стой тут", "стой здесь", "посмотри туда", "иди сюда", "подойди", "сядь", "присядь",
                "потанцуй", "что рядом", "кто рядом", "как ты", "как дела", "спасибо", "ты молодец", "отдай вещи", "верни вещи")) {
            if (!near) {
                say(player, Lines.pick(Lines.FAR, t));
                return;
            }
            if (has(text, "стой тут", "стой здесь")) {
                m.staying = true;
                alina.release();
                say(player, Lines.pick(Lines.STAY, t));
            } else if (has(text, "отдай вещи", "верни вещи")) {
                for (int s = 0; s < AlinaState.SLOTS; s++) {
                    if (m.items.get(s).isEmpty()) continue;
                    player.level().addFreshEntity(new ItemEntity(player.level(),
                            player.getX(), player.getY() + 0.5, player.getZ(), m.items.get(s)));
                    m.items.set(s, ItemStack.EMPTY);
                }
                say(player, Lines.pick(Lines.GIVE_BACK, t));
            } else if (has(text, "посмотри туда")) {
                alina.lookWhere(player.pick(40, 1.0F, false).getLocation());
                say(player, Lines.pick(Lines.LOOK, t));
            } else if (has(text, "иди сюда", "подойди")) {
                alina.release();
                if (alina.distanceToSqr(player) > 24 * 24) alina.teleportTo(player.getX(), player.getY(), player.getZ());
                else alina.go(player.getX(), player.getY(), player.getZ(), alina.distanceToSqr(player) > 36);
                say(player, Lines.pick(Lines.COME, t));
            } else if (has(text, "сядь", "присядь")) {
                m.staying = true;
                alina.release();
                alina.sit();
                say(player, Lines.pick(Lines.SIT, t));
            } else if (has(text, "потанцуй")) {
                alina.release();
                alina.dance();
                say(player, Lines.pick(Lines.DANCE, t));
            } else if (has(text, "что рядом", "кто рядом")) {
                int count = player.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(24)).size();
                say(player, count == 0 ? Lines.pick(Lines.SAFE, t) : String.format(Lines.pick(Lines.DANGER, t), count));
            } else if (has(text, "как ты", "как дела")) {
                say(player, Lines.pick(Lines.HOW, t) + " (привязанность: " + t + ")");
            } else {
                long now = player.level().getGameTime();
                if (now - m.lastThanks > 6000 || m.lastThanks == 0) {
                    m.lastThanks = now;
                    addTrust(player, m, state, 2);
                }
                say(player, Lines.pick(Lines.THANKS, m.trust));
            }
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
