package com.david.alina.client;

import com.david.alina.AlinaMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class AlinaClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AlinaMod.ALINA, AlinaRenderer::new);
    }
}
