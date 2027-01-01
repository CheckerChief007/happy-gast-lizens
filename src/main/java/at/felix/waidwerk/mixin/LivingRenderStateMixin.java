package at.felix.waidwerk.mixin;

import at.felix.waidwerk.client.CorpseState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class LivingRenderStateMixin implements CorpseState {
    @Unique
    private float waidwerk$hang;

    @Override
    public float waidwerk$hang() {
        return waidwerk$hang;
    }

    @Override
    public void waidwerk$setHang(float width) {
        waidwerk$hang = width;
    }

    @Unique
    private float waidwerk$lift;

    @Unique
    private float waidwerk$shift;

    @Override
    public float waidwerk$shift() {
        return waidwerk$shift;
    }

    @Override
    public void waidwerk$setShift(float shift) {
        waidwerk$shift = shift;
    }

    @Override
    public float waidwerk$lift() {
        return waidwerk$lift;
    }

    @Override
    public void waidwerk$setLift(float lift) {
        waidwerk$lift = lift;
    }
}
