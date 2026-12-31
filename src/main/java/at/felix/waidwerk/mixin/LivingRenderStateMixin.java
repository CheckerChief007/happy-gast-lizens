package at.felix.waidwerk.mixin;

import at.felix.waidwerk.client.CorpseState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class LivingRenderStateMixin implements CorpseState {
    @Unique
    private float waidwerk$lift;

    @Override
    public float waidwerk$lift() {
        return waidwerk$lift;
    }

    @Override
    public void waidwerk$setLift(float lift) {
        waidwerk$lift = lift;
    }
}
