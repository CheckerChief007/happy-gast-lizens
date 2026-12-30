package at.felix.waidwerk;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Funktioniert mit jedem Tier, das von Animal erbt (auch aus anderen Mods):
 * alle Zonen werden aus Hitbox und Blickrichtung berechnet.
 */
public class Hunting {
    private static final float MAX_STAMINA = 100;
    private static final Map<UUID, Float> STAMINA = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static final Map<UUID, Wound> WOUNDS = new HashMap<>();

    private static final class Wound {
        final Animal animal;
        int ticksLeft;
        final float damagePerSecond;
        Wound(Animal animal, int ticksLeft, float dps) {
            this.animal = animal;
            this.ticksLeft = ticksLeft;
            this.damagePerSecond = dps;
        }
    }

    static void register() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (blocked || !(entity instanceof Animal animal) || animal.isBaby()) return;
            if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer) {
                arrowHit(animal, arrow);
            } else if (source.getDirectEntity() instanceof ServerPlayer player
                    && player.getMainHandItem().is(Content.DAGGER)) {
                bleed(animal, 20 * 12, 1.0F);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            boolean wounded = WOUNDS.containsKey(entity.getUUID());
            boolean byHunter = source.getEntity() instanceof ServerPlayer p
                    && (p.getMainHandItem().is(Content.DAGGER) || p.getMainHandItem().getItem() instanceof BowItem);
            if (!(entity instanceof Animal animal) || animal.isBaby() || !(wounded || byHunter)) return;
            if (!(animal.level() instanceof ServerLevel level)) return;
            ItemStack carcass = new ItemStack(Content.CARCASS);
            carcass.set(DataComponents.ITEM_NAME, animal.getType().getDescription());
            level.addFreshEntity(new ItemEntity(level, animal.getX(), animal.getY() + 0.3, animal.getZ(), carcass));
        });

        ServerTickEvents.END_SERVER_TICK.register(Hunting::tick);
    }

    /** Herz und Kopf (rot): vorne. Lunge und Bauch (gelb): Mitte. */
    private static Vec3 point(LivingEntity e, double forward, double height) {
        float yaw = (float) Math.toRadians(e.yBodyRot);
        Vec3 dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        return e.position().add(dir.scale(e.getBbWidth() * forward)).add(0, e.getBbHeight() * height, 0);
    }

    private static List<Vec3> redPoints(LivingEntity e) {
        return List.of(point(e, 0.55, 0.85), point(e, 0.25, 0.5));
    }

    private static List<Vec3> yellowPoints(LivingEntity e) {
        return List.of(point(e, 0.0, 0.65), point(e, -0.3, 0.45));
    }

    private static void arrowHit(Animal animal, AbstractArrow arrow) {
        Vec3 from = arrow.position();
        Vec3 to = from.add(arrow.getDeltaMovement().normalize().scale(animal.getBbWidth() + 4));
        AABB box = animal.getBoundingBox().inflate(0.3);
        Vec3 hit = box.clip(from, to).orElse(from);
        Vec3 dir = arrow.getDeltaMovement().normalize();
        double radius = Math.max(0.2, animal.getBbWidth() * 0.25);

        // Abstand der Flugbahn zum Punkt, damit auch Treffer "durch" den Koerper zaehlen
        if (redPoints(animal).stream().anyMatch(p -> distance(p, hit, dir) < radius)) {
            bleed(animal, 20 * 2, 1000F); // tot nach 1 Sekunde
        } else if (yellowPoints(animal).stream().anyMatch(p -> distance(p, hit, dir) < radius)) {
            bleed(animal, 20 * 20, 0.5F);
        }
    }

    private static double distance(Vec3 point, Vec3 origin, Vec3 dir) {
        Vec3 rel = point.subtract(origin);
        return rel.subtract(dir.scale(rel.dot(dir))).length();
    }

    private static void bleed(Animal animal, int ticks, float dps) {
        Wound old = WOUNDS.get(animal.getUUID());
        if (old != null && old.damagePerSecond >= dps) return;
        WOUNDS.put(animal.getUUID(), new Wound(animal, ticks, dps));
    }

    private static void tick(MinecraftServer server) {
        int time = server.getTickCount();

        for (Wound w : new ArrayList<>(WOUNDS.values())) {
            if (!w.animal.isAlive() || w.ticksLeft-- <= 0 || !(w.animal.level() instanceof ServerLevel level)) {
                WOUNDS.remove(w.animal.getUUID());
                continue;
            }
            if (w.ticksLeft % 20 == 0) {
                level.sendParticles(new DustParticleOptions(0x8A0303, 1.0F),
                        w.animal.getX(), w.animal.getY() + 0.2, w.animal.getZ(), 6, 0.2, 0.1, 0.2, 0);
                w.animal.hurtServer(level, level.damageSources().magic(), w.damagePerSecond);
            }
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            ServerLevel level = (ServerLevel) player.level();
            boolean bow = player.getMainHandItem().getItem() instanceof BowItem
                    || player.getOffhandItem().getItem() instanceof BowItem;
            boolean hunting = bow || player.getMainHandItem().is(Content.DAGGER);
            boolean focus = bow && player.isShiftKeyDown();

            float stamina = STAMINA.getOrDefault(id, MAX_STAMINA);
            boolean drawing = player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem;
            if (drawing) stamina -= focus ? 1.5F : 1.0F;
            else if (player.isSprinting()) stamina -= 0.8F;
            else if (focus) stamina -= 0.3F;
            else stamina += 0.7F;
            stamina = Math.clamp(stamina, 0, MAX_STAMINA);
            STAMINA.put(id, stamina);
            if (drawing && stamina <= 0) player.stopUsingItem(); // Arm gibt nach

            Vec3 last = LAST_POS.put(id, player.position());
            double moved = last == null ? 0 : last.distanceTo(player.position());
            int noise = moved < 0.01 ? 0 : player.isShiftKeyDown() ? 3 : player.isSprinting() ? 20 : 10;

            if (!hunting || player.isCreative() || player.isSpectator()) noise = 0;
            if (time % 10 == 0 && noise > 0) scare(level, player, noise);

            if (hunting && time % 5 == 0) {
                player.sendSystemMessage(Component.translatable("hud.waidwerk",
                        (int) stamina, Component.translatable("hud.waidwerk.noise." +
                                (noise == 0 ? "silent" : noise <= 3 ? "quiet" : noise <= 10 ? "normal" : "loud"))), true);
            }

            if (focus && stamina > 0 && time % 5 == 0) {
                for (Animal a : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(32),
                        a -> !a.isBaby() && player.hasLineOfSight(a))) {
                    redPoints(a).forEach(p -> dot(level, player, p, 0xFF2020));
                    yellowPoints(a).forEach(p -> dot(level, player, p, 0xFFD800));
                }
            }
        }
    }

    /** Punkt leicht Richtung Spieler verschoben, sonst verdeckt ihn das Tier. Nur der Jaeger sieht ihn. */
    private static void dot(ServerLevel level, ServerPlayer player, Vec3 p, int color) {
        Vec3 toEye = player.getEyePosition().subtract(p);
        Vec3 shown = p.add(toEye.normalize().scale(0.55));
        level.sendParticles(player, new DustParticleOptions(color, 0.6F), true, true,
                shown.x, shown.y, shown.z, 1, 0, 0, 0, 0);
    }

    private static void scare(ServerLevel level, ServerPlayer player, int radius) {
        for (Animal a : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(radius),
                a -> a.distanceTo(player) <= radius)) {
            Vec3 away = DefaultRandomPos.getPosAway(a, 16, 7, player.position());
            if (away != null) a.getNavigation().moveTo(away.x, away.y, away.z, 1.5);
        }
    }
}
