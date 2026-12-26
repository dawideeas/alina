package com.david.alina.client;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

// ВАЖНО: не наследоваться от AvatarRenderState, иначе игра рисует обычного игрока (Стива)
public class AlinaRenderState extends HumanoidRenderState {
    public boolean downed;
}
