package com.david.alina;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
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

    static void register() {
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Data.TYPE, Data.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (payload, context) -> {
            var player = context.player();
            AlinaState.Memory m = AlinaState.get(player.level().getServer()).of(player.getUUID());
            List<ItemStack> copy = new ArrayList<>();
            m.items.forEach(s -> copy.add(s.copy()));
            ServerPlayNetworking.send(player, new Data(copy, (int) Math.ceil(m.health), m.food, m.downed));
        });
    }
}
