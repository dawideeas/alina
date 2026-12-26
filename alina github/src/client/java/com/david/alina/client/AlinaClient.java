package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.AlinaMod;
import com.david.alina.AlinaNet;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import org.lwjgl.glfw.GLFW;

public class AlinaClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AlinaMod.ALINA, AlinaRenderer::new);

        // клавиша N (меняется в настройках управления)
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.alina.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, KeyMapping.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) {
                if (client.player != null && client.screen == null) client.setScreen(new AlinaInventoryScreen());
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(AlinaNet.Data.TYPE, (data, context) -> {
            if (context.client().screen instanceof AlinaInventoryScreen screen) screen.update(data);
        });

        // "эй отдай алмазы": ищем по названиям на языке игрока
        ClientPlayNetworking.registerGlobalReceiver(AlinaNet.Find.TYPE, (data, context) ->
                ClientPlayNetworking.send(new AlinaNet.Drop(ItemSearch.find(data.query(), data.items()))));

        // правый клик по Алине открывает меню (с шифтом или если лежит, клик уходит на сервер)
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && !player.isSpectator()
                    && !player.isShiftKeyDown() && entity instanceof AlinaEntity alina && !alina.isDowned()) {
                Minecraft.getInstance().setScreen(new AlinaScreen(alina));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
    }
}
