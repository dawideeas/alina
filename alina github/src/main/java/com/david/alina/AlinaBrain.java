package com.david.alina;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.Locale;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.tags.BlockTags;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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

    /** Капс, точки, ё, растянутые буквы ("смотриии") не мешают. */
    static String normalize(String raw) {
        String text = raw.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replaceAll("[^\\p{L}\\p{Nd}]+", " ")
                .replaceAll("(\\p{L})\\1{2,}", "$1")
                .trim();
        return " " + text + " ";
    }

    private static final Pattern GIVE = Pattern.compile(" (?:отдай|верни|дай|кинь)(?: мне)? (.+) $");
    private static final Map<UUID, Long> ASKED = new HashMap<>();
    private static final Map<UUID, Long> LAST_YES = new HashMap<>();

    /** Выбрасывает предмет из инвентаря игроку. */
    static void giveSlot(ServerPlayer player, int slot) {
        AlinaState state = AlinaState.get(player.level().getServer());
        AlinaState.Memory m = state.of(player.getUUID());
        if (slot < 0 || slot >= AlinaState.SLOTS || m.items.get(slot).isEmpty()) {
            say(player, Lines.pick(Lines.NO_ITEM, m.trust));
            return;
        }
        ItemStack stack = m.items.get(slot);
        m.items.set(slot, ItemStack.EMPTY);
        state.setDirty();
        toss(player, find(player.level().getServer(), m.entityId), stack);
        say(player, Lines.pick(Lines.GIVE_ONE, m.trust));
    }

    /** Кидает предмет от Алины в сторону игрока (или сразу к игроку, если она далеко). */
    static void toss(ServerPlayer player, AlinaEntity alina, ItemStack stack) {
        boolean near = alina != null && alina.level() == player.level() && alina.distanceToSqr(player) < 8 * 8;
        Vec3 from = near ? alina.position().add(0, 1.2, 0) : player.position().add(0, 0.5, 0);
        Vec3 speed = near ? player.position().add(0, 1, 0).subtract(from).normalize().scale(0.3) : Vec3.ZERO;
        ItemEntity drop = new ItemEntity(player.level(), from.x, from.y, from.z, stack);
        drop.setDeltaMovement(speed); // без владельца, сама обратно не подберёт
        drop.setPickUpDelay(10);
        player.level().addFreshEntity(drop);
    }

    static void onChat(ServerPlayer player, String raw) {
        String text = normalize(raw);
        if (text.trim().split(" ").length > 7) return; // длинные фразы это не команды
        AlinaState state = AlinaState.get(player.level().getServer());
        AlinaState.Memory m = state.of(player.getUUID());
        AlinaEntity alina = find(player.level().getServer(), m.entityId);
        boolean near = alina != null && alina.level() == player.level();
        int t = m.trust;

        if (m.downed) {
            if (has(text, "пойдем", "идем", "за мной", "стой", "сюда", "как ты", "алина")) {
                player.sendSystemMessage(Component.literal("Alina мертва. Подойди, зажми шифт и держи ПКМ."));
            }
            return;
        }

        // ответ на её вопрос
        Long until = ASKED.get(player.getUUID());
        if (until != null && player.level().getGameTime() < until) {
            if (has(text, "нет", "не", "неа", "не надо", "не пойдем", "потом")) {
                ASKED.remove(player.getUUID());
                say(player, Lines.pick(Lines.ANSWER_NO, t));
                return;
            }
            if (has(text, "да", "ага", "давай", "конечно", "пошли", "пойдем", "го", "погнали", "ок", "оке")) {
                ASKED.remove(player.getUUID());
                say(player, Lines.pick(Lines.ANSWER_YES, t));
                m.staying = false;
                if (near) alina.release();
                long now = player.level().getGameTime();
                if (now - LAST_YES.getOrDefault(player.getUUID(), -10000L) > 2400) {
                    LAST_YES.put(player.getUUID(), now);
                    addTrust(player, m, state, 5);
                }
                state.setDirty();
                return;
            }
        }

        if (has(text, "отдай вещи", "верни вещи", "отдай все", "верни все", "отдай мне все")) {
            for (int s = 0; s < AlinaState.SLOTS; s++) {
                if (m.items.get(s).isEmpty()) continue;
                toss(player, alina, m.items.get(s));
                m.items.set(s, ItemStack.EMPTY);
            }
            say(player, Lines.pick(Lines.GIVE_BACK, t));
            state.setDirty();
            return;
        }
        Matcher give = GIVE.matcher(text);
        if (give.find()) {
            ServerPlayNetworking.send(player, new AlinaNet.Find(give.group(1), AlinaNet.copy(m)));
            return;
        }

        if (has(text, "запомни дом", "это наш дом", "это дом", "тут будет дом", "тут наш дом", "здесь наш дом")) {
            m.home = player.blockPosition();
            say(player, Lines.pick(Lines.SET_HOME, t));
        } else if (has(text, "где дом", "где наш дом", "где мы живем", "как домой", "где наша база")) {
            if (m.home == null) {
                say(player, Lines.pick(Lines.NO_HOME, t));
            } else {
                if (near) alina.lookWhere(Vec3.atCenterOf(m.home));
                say(player, String.format(Lines.pick(Lines.HOME, t),
                        "X " + m.home.getX() + ", Y " + m.home.getY() + ", Z " + m.home.getZ()));
            }
        } else {
            boolean stay = has(text, "стой", "стоять", "жди", "жди тут", "жди здесь", "подожди", "останься", "не ходи за мной");
            boolean look = has(text, "посмотри", "смотри", "смари", "глянь", "гляди", "взгляни", "зацени",
                    "что там", "че там", "шо там", "что это там");
            boolean come = has(text, "сюда", "подойди", "ко мне", "подбеги");
            boolean sit = has(text, "сядь", "присядь", "садись", "посиди");
            boolean dance = has(text, "потанцуй", "танцуй", "станцуй", "потанцуем");
            boolean scan = has(text, "что рядом", "кто рядом", "есть кто", "кто тут", "есть мобы", "мобы есть", "проверь мобов");
            boolean how = has(text, "как ты", "как дела", "ты как", "как настроение", "че как", "как самочувствие", "как делишки");
            boolean thanks = has(text, "спасибо", "спс", "пасиб", "благодарю", "молодец", "умница", "красава");
            boolean follow = has(text, "пойдем", "идем", "пошли", "за мной", "погнали", "следуй", "не отставай", "топаем");
            if (!(stay || look || come || sit || dance || scan || how || thanks || follow)) return;

            if (!near) {
                if (follow) {
                    m.staying = false;
                    say(player, Lines.pick(Lines.FOLLOW, t));
                    state.setDirty();
                } else {
                    say(player, Lines.pick(Lines.FAR, t));
                }
                return;
            }
            if (stay) {
                m.staying = true;
                alina.release();
                say(player, Lines.pick(Lines.STAY, t));
            } else if (look) {
                describe(player, alina, m);
            } else if (come) {
                alina.release();
                if (alina.distanceToSqr(player) > 24 * 24) alina.teleportTo(player.getX(), player.getY(), player.getZ());
                else alina.go(player.getX(), player.getY(), player.getZ(), alina.distanceToSqr(player) > 36);
                say(player, Lines.pick(Lines.COME, t));
            } else if (sit) {
                m.staying = true;
                alina.release();
                alina.sit();
                say(player, Lines.pick(Lines.SIT, t));
            } else if (dance) {
                alina.release();
                alina.dance();
                say(player, Lines.pick(Lines.DANCE, t));
            } else if (scan) {
                int count = player.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(24)).size();
                say(player, count == 0 ? Lines.pick(Lines.SAFE, t) : String.format(Lines.pick(Lines.DANGER, t), count));
            } else if (how) {
                say(player, Lines.pick(Lines.HOW, t) + " (привязанность: " + t + ")");
            } else if (thanks) {
                long now = player.level().getGameTime();
                if (now - m.lastThanks > 6000 || m.lastThanks == 0) {
                    m.lastThanks = now;
                    addTrust(player, m, state, 2);
                }
                say(player, Lines.pick(Lines.THANKS, m.trust));
            } else {
                m.staying = false;
                alina.release();
                say(player, Lines.pick(Lines.FOLLOW, t));
            }
        }
        state.setDirty();
    }

    /** Отправляет строку, подставляя вместо %s название, которое клиент переведёт сам. */
    static void sayNamed(ServerPlayer player, String line, Component name) {
        String[] parts = line.split("%s", -1);
        MutableComponent text = Component.literal(parts[0]);
        if (parts.length > 1) text.append(name).append(parts[1]);
        player.sendSystemMessage(text);
    }

    /** Что она видит там, куда смотрит игрок. */
    private static void describe(ServerPlayer player, AlinaEntity alina, AlinaState.Memory m) {
        ServerLevel level = player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 dir = player.getViewVector(1.0F);
        HitResult hit = player.pick(64, 1.0F, false);
        double range = hit.getType() == HitResult.Type.MISS ? 48 : hit.getLocation().distanceTo(eye) + 2;
        alina.lookWhere(eye.add(dir.scale(Math.min(range, 40))));

        LivingEntity seen = null;
        double best = 0.97; // в пределах ~14 градусов от прицела
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(48),
                e -> e != player && e != alina && e.isAlive() && player.hasLineOfSight(e))) {
            double dot = e.getBoundingBox().getCenter().subtract(eye).normalize().dot(dir);
            if (dot > best) {
                best = dot;
                seen = e;
            }
        }

        Vec3 flat = new Vec3(dir.x, 0, dir.z).normalize();
        boolean village = false;
        for (int d = 16; d <= 96 && !village; d += 16) {
            BlockPos pos = BlockPos.containing(player.position().add(flat.scale(d)));
            village = level.isLoaded(pos) && level.isVillage(pos);
        }

        if (seen instanceof Monster) {
            sayNamed(player, Lines.pick(Lines.SEE_MONSTER, m.trust), seen.getDisplayName());
        } else if (village || seen instanceof Villager) {
            ask(player, alina, Lines.pick(Lines.SEE_VILLAGE, m.trust), Component.empty());
        } else if (seen != null) {
            sayNamed(player, Lines.pick(Lines.SEE_MOB, m.trust), seen.getDisplayName());
        } else if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            BlockState there = level.getBlockState(block.getBlockPos());
            String id = BuiltInRegistries.BLOCK.getKey(there.getBlock()).getPath();
            Component name = there.getBlock().getName();
            if (id.endsWith("_ore") || id.contains("chest") || id.equals("spawner")) {
                ask(player, alina, Lines.pick(Lines.SEE_TREASURE, m.trust), name);
            } else if (there.is(BlockTags.FLOWERS)) {
                sayNamed(player, Lines.pick(Lines.SEE_FLOWER, m.trust), name);
            } else if (there.is(BlockTags.LOGS) || there.is(BlockTags.LEAVES)) {
                say(player, Lines.pick(Lines.SEE_TREE, m.trust));
            } else {
                sayNamed(player, Lines.pick(Lines.SEE_BLOCK, m.trust), name);
            }
        } else {
            say(player, Lines.pick(Lines.SEE_NOTHING, m.trust));
        }
    }

    private static void ask(ServerPlayer player, AlinaEntity alina, String line, Component name) {
        sayNamed(player, line, name);
        player.sendSystemMessage(Component.literal("§7(ответь ей: да или нет)"));
        ASKED.put(player.getUUID(), player.level().getGameTime() + 600); // 30 секунд
        alina.lookWhere(player.getEyePosition());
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
