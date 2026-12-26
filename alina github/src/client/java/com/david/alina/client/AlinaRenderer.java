package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.AlinaMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

public class AlinaRenderer extends HumanoidMobRenderer<AlinaEntity, AvatarRenderState, PlayerModel> {
    private static final Identifier SKIN =
            Identifier.fromNamespaceAndPath(AlinaMod.ID, "textures/entity/alina.png");

    public AlinaRenderer(EntityRendererProvider.Context context) {
        // true = тонкие руки, как на скине
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true), 0.5F);
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new AvatarRenderState();
    }

    @Override
    public void extractRenderState(AlinaEntity entity, AvatarRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        // второй слой скина
        state.showHat = true;
        state.showJacket = true;
        state.showLeftSleeve = true;
        state.showRightSleeve = true;
        state.showLeftPants = true;
        state.showRightPants = true;
        state.isPassenger = entity.isSitting(); // поза сидя
        if (entity.isDowned()) state.deathTime = 20.0F; // лежит без сознания
    }

    @Override
    protected void scale(AvatarRenderState state, PoseStack pose) {
        if (state.isPassenger) pose.translate(0.0F, 0.625F, 0.0F); // опускаем на пол
        pose.scale(0.9375F, 0.9375F, 0.9375F); // ростом как игрок
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState state) {
        return SKIN;
    }
}
