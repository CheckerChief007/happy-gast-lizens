package at.felix.waidwerk;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Trefferzonen aus Hitbox und Blickrichtung, gleich fuer Server (Treffer) und Client (Fokus). */
public final class Zones {
    private static Vec3 point(LivingEntity e, Vec3 pos, float bodyRot, double forward, double height) {
        float yaw = (float) Math.toRadians(bodyRot);
        Vec3 dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        return pos.add(dir.scale(e.getBbWidth() * forward)).add(0, e.getBbHeight() * height, 0);
    }

    /** Kopf und Herz. */
    public static List<Vec3> red(LivingEntity e, Vec3 pos, float bodyRot) {
        return List.of(point(e, pos, bodyRot, 0.55, 0.85), point(e, pos, bodyRot, 0.25, 0.5));
    }

    /** Lunge und Bauch. */
    public static List<Vec3> yellow(LivingEntity e, Vec3 pos, float bodyRot) {
        return List.of(point(e, pos, bodyRot, 0.0, 0.65), point(e, pos, bodyRot, -0.3, 0.45));
    }
}
