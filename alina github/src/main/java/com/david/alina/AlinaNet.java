package com.david.alina;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Пакеты для меню инвентаря: клиент спрашивает, сервер отвечает. */
public final class AlinaNet {
    public record Request() implements CustomPacketPayload {
        public static final Type<Request> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AlinaMod.ID, "inv_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.unit(new Request());

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    public record Data(List<ItemStack> items, int health, int food, boolean downed) implements CustomPacketPayload {
        public static final Type<Data> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AlinaMod.ID, "inv_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Data> CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_LIST_STREAM_CODEC, Data::items,
                ByteBufCodecs.VAR_INT, Data::health,
                ByteBufCodecs.VAR_INT, Data::food,
                ByteBufCodecs.BOOL, Data::downed,
                Data::new);

        @Override
        public Type<Data> type() {
            return TYPE;
        }
    }

    /** Клиент просит выбросить предмет из слота (-1: такого нет). */
    public record Drop(int slot) implements CustomPacketPayload {
        public static final Type<Drop> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AlinaMod.ID, "inv_drop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Drop> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Drop::slot, Drop::new);

        @Override
        public Type<Drop> type() {
            return TYPE;
        }
    }

    /** Сервер просит клиента найти предмет по названию: русские названия знает только клиент. */
    public record Find(String query, List<ItemStack> items) implements CustomPacketPayload {
        public static final Type<Find> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AlinaMod.ID, "inv_find"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Find> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Find::query,
                ItemStack.OPTIONAL_LIST_STREAM_CODEC, Find::items,
                Find::new);

        @Override
        public Type<Find> type() {
            return TYPE;
        }
    }

    static List<ItemStack> copy(AlinaState.Memory m) {
        List<ItemStack> copy = new ArrayList<>();
        m.items.forEach(s -> copy.add(s.copy()));
        return copy;
    }

    private static void sendData(ServerPlayer player) {
        AlinaState.Memory m = AlinaState.get(player.level().getServer()).of(player.getUUID());
        ServerPlayNetworking.send(player, new Data(copy(m), (int) Math.ceil(m.health), m.food, m.downed));
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Data.TYPE, Data.CODEC);
        PayloadTypeRegistry.playC2S().register(Drop.TYPE, Drop.CODEC);
        PayloadTypeRegistry.playS2C().register(Find.TYPE, Find.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE,
                (payload, context) -> sendData(context.player()));
        ServerPlayNetworking.registerGlobalReceiver(Drop.TYPE, (payload, context) -> {
            AlinaBrain.giveSlot(context.player(), payload.slot());
            sendData(context.player());
        });
    }
}
