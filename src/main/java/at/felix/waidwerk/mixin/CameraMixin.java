package at.felix.waidwerk.mixin;

import at.felix.waidwerk.client.Focus;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Leichter Zoom im Fokus. */
@Mixin(Camera.class)
public class CameraMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void waidwerk$zoom(float partialTick, CallbackInfoReturnable<Float> cir) {
        float amount = Focus.amount(partialTick);
        if (amount > 0) cir.setReturnValue(cir.getReturnValueF() * (1 - 0.25F * amount));
    }
}
