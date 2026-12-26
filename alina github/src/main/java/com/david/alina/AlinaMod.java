package com.david.alina;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public class AlinaMod implements ModInitializer {
    public static final String ID = "alina";
    public static EntityType<AlinaEntity> ALINA;

    @Override
    public void onInitialize() {
        Identifier id = Identifier.fromNamespaceAndPath(ID, "alina");
        ALINA = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                id,
                EntityType.Builder.of(AlinaEntity::new, MobCategory.MISC)
                        .sized(0.6F, 1.8F).clientTrackingRange(10).build(ResourceKey.create(Registries.ENTITY_TYPE, id)));
        FabricDefaultAttributeRegistry.register(ALINA, AlinaEntity.createAttributes());
        AlinaNet.register();

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                AlinaBrain.onJoin(handler.getPlayer()));
        ServerTickEvents.END_SERVER_TICK.register(AlinaBrain::tick);
        ServerMessageEvents.CHAT_MESSAGE.register((message, player, params) ->
                AlinaBrain.onChat(player, message.signedContent()));
        ServerLivingEntityEvents.AFTER_DEATH.register(AlinaBrain::onDeath);

        // для проверки: /alina trust 100 (нужны читы)
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) ->
                dispatcher.register(Commands.literal("alina")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("trust")
                                .then(Commands.argument("value", IntegerArgumentType.integer(0, 10000))
                                        .executes(ctx -> {
                                            var player = ctx.getSource().getPlayerOrException();
                                            var state = AlinaState.get(ctx.getSource().getServer());
                                            state.of(player.getUUID()).trust = IntegerArgumentType.getInteger(ctx, "value");
                                            state.setDirty();
                                            return 1;
                                        })))));
    }
}
