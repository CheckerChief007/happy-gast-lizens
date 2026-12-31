package at.felix.waidwerk.client;

import at.felix.waidwerk.Content;
import at.felix.waidwerk.Zones;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.phys.Vec3;

final class Hud {
    /** Abgedunkelter Rand und die Trefferpunkte direkt auf dem Tier. */
    static void focus(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        float partial = delta.getGameTimeDeltaPartialTick(false);
        float amount = Focus.amount(partial);
        if (amount <= 0 || mc.level == null) return;

        int w = g.guiWidth(), h = g.guiHeight();
        int dark = (int) (190 * amount) << 24;
        g.fillGradient(0, 0, w, h / 3, dark, 0);
        g.fillGradient(0, h - h / 3, w, h, 0, dark);
        for (int i = 0; i < w / 6; i += 3) {
            int alpha = (int) (150 * amount * (1 - i / (w / 6.0F))) << 24;
            g.fill(i, 0, i + 3, h, alpha);
            g.fill(w - i - 3, 0, w - i, h, alpha);
        }
        if (!Focus.active) return;

        Camera camera = mc.gameRenderer.mainCamera();
        float pulse = 1 + 0.18F * Mth.sin((System.currentTimeMillis() % 100000) / 130.0F);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity e) || !Focus.isTarget(e)) continue;
            Vec3 pos = e.getPosition(partial);
            float rot = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
            for (Vec3 p : Zones.yellow(e, pos, rot)) marker(g, mc, camera, p, 0xFFD21E, 1);
            for (Vec3 p : Zones.red(e, pos, rot)) marker(g, mc, camera, p, 0xFF2626, pulse);
        }
    }

    private static void marker(GuiGraphicsExtractor g, Minecraft mc, Camera camera, Vec3 point, int color, float size) {
        Vec3 rel = point.subtract(camera.position());
        if (rel.x * camera.forwardVector().x() + rel.y * camera.forwardVector().y()
                + rel.z * camera.forwardVector().z() <= 0.1) return; // hinter der Kamera
        Vec3 ndc = mc.gameRenderer.projectPointToScreen(point);
        int x = (int) ((ndc.x + 1) / 2 * g.guiWidth());
        int y = (int) ((1 - ndc.y) / 2 * g.guiHeight());
        float r = Mth.clamp((float) (28 / rel.length()), 2.0F, 7.0F) * size;
        disc(g, x, y, r * 2.0F, 0x35000000 | color);
        disc(g, x, y, r * 1.4F, 0x70000000 | color);
        disc(g, x, y, r, 0xFF000000 | color);
        disc(g, x, y, r * 0.35F, 0xD0FFFFFF);
    }

    private static void disc(GuiGraphicsExtractor g, int cx, int cy, float r, int argb) {
        int radius = Math.max(1, Math.round(r));
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.sqrt(radius * radius - dy * dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, argb);
        }
    }

    /** Ausdauerleiste und Laerm ueber der Hotbar, nur mit Bogen oder Dolch. */
    static void stamina(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || p.isSpectator()) return;
        boolean hunting = p.getMainHandItem().getItem() instanceof BowItem
                || p.getOffhandItem().getItem() instanceof BowItem || p.getMainHandItem().is(Content.DAGGER);
        if (!hunting) return;

        int value = p.getAttachedOrElse(Content.STAMINA, 100);
        int noise = p.getAttachedOrElse(Content.NOISE, 0);
        int width = 120;
        int x = g.guiWidth() / 2 - width / 2;
        int y = g.guiHeight() - 74;
        int color = value > 50 ? 0xFF6EDC5A : value > 20 ? 0xFFFFC832 : 0xFFFF4632;
        g.fill(x - 2, y - 2, x + width + 2, y + 7, 0xC0000000);
        g.fill(x, y, x + width, y + 5, 0xFF3A3A3A);
        g.fill(x, y, x + width * value / 100, y + 5, color);
        g.text(mc.font, Component.translatable("hud.waidwerk.stamina"), x - 2, y - 12, 0xFFFFFFFF);

        String[] names = {"silent", "quiet", "normal", "loud"};
        int[] colors = {0xFFAAAAAA, 0xFF6EDC5A, 0xFFFFC832, 0xFFFF4632};
        Component label = Component.translatable("hud.waidwerk.noise." + names[noise]);
        g.text(mc.font, label, x + width + 2 - mc.font.width(label), y - 12, colors[noise]);
    }
}
