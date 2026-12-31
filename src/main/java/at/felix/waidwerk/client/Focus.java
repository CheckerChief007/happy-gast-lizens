package at.felix.waidwerk.client;

import at.felix.waidwerk.Content;
import at.felix.waidwerk.mixin.GameRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.BowItem;

/** Fokusmodus: Bogen in der Hand und schleichen. */
public final class Focus {
    private static final Identifier EFFECT = Content.id("focus");
    public static boolean active;
    private static float amount, lastAmount;

    static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        active = p != null && p.isShiftKeyDown() && p.getAttachedOrElse(Content.STAMINA, 100) > 0
                && (p.getMainHandItem().getItem() instanceof BowItem || p.getOffhandItem().getItem() instanceof BowItem);
        lastAmount = amount;
        amount = Math.clamp(amount + (active ? 0.2F : -0.25F), 0, 1);

        Identifier current = mc.gameRenderer.currentPostEffect();
        if (active && current == null) ((GameRendererAccessor) mc.gameRenderer).waidwerk$setPostEffect(EFFECT);
        else if (!active && EFFECT.equals(current)) mc.gameRenderer.clearPostEffect();
    }

    /** 0 bis 1, weich eingeblendet. */
    public static float amount(float partialTick) {
        return lastAmount + (amount - lastAmount) * partialTick;
    }

    public static boolean isTarget(LivingEntity e) {
        LocalPlayer p = Minecraft.getInstance().player;
        return active && p != null && e instanceof Animal && !e.isBaby() && !e.hasAttached(Content.CORPSE)
                && e.distanceToSqr(p) < 32 * 32 && p.hasLineOfSight(e);
    }
}
