package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.AlinaMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;

public class AlinaClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AlinaMod.ALINA, AlinaRenderer::new);

        // правый клик по Алине открывает меню
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && !player.isSpectator()
                    && entity instanceof AlinaEntity alina) {
                Minecraft.getInstance().setScreen(new AlinaScreen(alina));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
}
