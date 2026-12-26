package com.david.alina.client;

import com.david.alina.AlinaEntity;
import com.david.alina.AlinaMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.Identifier;

public class AlinaRenderer extends HumanoidMobRenderer<AlinaEntity, AlinaRenderState, HumanoidModel<AlinaRenderState>> {
    private static final Identifier SKIN =
            Identifier.fromNamespaceAndPath(AlinaMod.ID, "textures/entity/alina.png");

    public AlinaRenderer(EntityRendererProvider.Context context) {
        // слой игрока с тонкими руками, второй слой скина входит в него
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM)), 0.5F);
    }

    @Override
    public AlinaRenderState createRenderState() {
        return new AlinaRenderState();
    }

    @Override
    public void extractRenderState(AlinaEntity entity, AlinaRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.isPassenger = entity.isSitting(); // поза сидя
        state.downed = entity.isDowned();
        if (state.downed) { // лежит и не шевелится
            state.yRot = 0;
            state.xRot = 0;
            state.walkAnimationPos = 0;
            state.walkAnimationSpeed = 0;
            state.ageInTicks = 0;
        }
    }

    @Override
    protected void setupRotations(AlinaRenderState state, PoseStack pose, float bodyRot, float scale) {
        if (!state.downed) {
            super.setupRotations(state, pose, bodyRot, scale);
            return;
        }
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
        pose.translate(0.0F, 0.13F, -0.9F);            // тело по центру хитбокса
        pose.mulPose(Axis.XP.rotationDegrees(90.0F));  // на спину
    }

    @Override
    protected void scale(AlinaRenderState state, PoseStack pose) {
        if (state.isPassenger) pose.translate(0.0F, 0.625F, 0.0F); // опускаем на пол
        pose.scale(0.9375F, 0.9375F, 0.9375F); // ростом как игрок
    }

    @Override
    public Identifier getTextureLocation(AlinaRenderState state) {
        return SKIN;
    }
}
