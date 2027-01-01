package at.felix.waidwerk.mixin;

import at.felix.waidwerk.Content;
import at.felix.waidwerk.client.CorpseState;
import at.felix.waidwerk.client.Focus;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public class LivingRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void waidwerk$extract(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        if (Focus.isTarget(entity)) state.outlineColor = 0xFFFFC43C;

        Long died = entity.getAttached(Content.CORPSE);
        float lift = 0;
        float shift = 0;
        if (died != null) {
            // Umkippen wie beim normalen Tod, aber liegen bleiben
            float progress = Math.clamp((entity.level().getGameTime() - died + partialTick) / 20.0F, 0, 1);
            state.deathTime = 1 + progress * 19;
            state.walkAnimationSpeed = 0;
            state.yRot = 0;
            state.xRot = 0;
            lift = state.boundingBoxWidth * 0.42F * progress;
            shift = state.boundingBoxHeight * 0.5F * progress;
        }
        float hang = 0;
        if (entity.hasAttached(Content.HUNG)) {
            // am Hinterteil, Kopf nach unten
            hang = state.boundingBoxWidth;
            state.deathTime = 0;
            state.walkAnimationSpeed = 0;
            state.yRot = 0;
            state.xRot = 0;
            lift = 0;
            shift = 0;
        }
        ((CorpseState) state).waidwerk$setHang(hang);
        ((CorpseState) state).waidwerk$setLift(lift);
        ((CorpseState) state).waidwerk$setShift(shift);
    }

    @Inject(method = "setupRotations", at = @At("HEAD"))
    private void waidwerk$lift(LivingEntityRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo ci) {
        float lift = ((CorpseState) state).waidwerk$lift();
        if (lift > 0) pose.translate(0.0F, lift, 0.0F);
    }

    /** Nach dem Umkippen zurueckschieben, damit der Koerper auf der Klickflaeche liegt. */
    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void waidwerk$center(LivingEntityRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo ci) {
        float shift = ((CorpseState) state).waidwerk$shift();
        if (shift > 0) pose.translate(0.0F, -shift, 0.0F);

        float hang = ((CorpseState) state).waidwerk$hang();
        if (hang > 0) {
            // Koerperachse unter die Kette ruecken und die Schnauze nach unten kippen
            pose.translate(0.0F, hang * 1.05F, state.boundingBoxHeight * 0.7F);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
        }
    }
}
