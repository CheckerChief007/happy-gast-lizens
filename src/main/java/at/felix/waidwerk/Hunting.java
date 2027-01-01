package at.felix.waidwerk;

import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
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
        ServerPlayer heartShot;
        Wound(Animal animal, int ticksLeft, float dps) {
            this.animal = animal;
            this.ticksLeft = ticksLeft;
            this.damagePerSecond = dps;
        }
    }

    private static final Set<Animal> CORPSES = new HashSet<>();
    private static final Set<UUID> SKINNING = new HashSet<>();
    private static final int CORPSE_LIFETIME = 20 * 60 * 5;

    static void register() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (blocked || !(entity instanceof Animal animal) || !huntable(animal)) return;
            if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer) {
                arrowHit(animal, arrow);
            } else if (source.getDirectEntity() instanceof ServerPlayer player
                    && player.getMainHandItem().is(Content.DAGGER)) {
                bleed(animal, 20 * 12, 1.0F);
            }
        });

        // Gejagte Tiere verschwinden nicht, sondern bleiben liegen, bis man sie haeutet.
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof Animal animal) || !huntable(animal)) return true;
            boolean byHunter = source.getEntity() instanceof ServerPlayer p
                    && (p.getMainHandItem().is(Content.DAGGER) || p.getMainHandItem().getItem() instanceof BowItem
                        || source.getDirectEntity() instanceof AbstractArrow);
            if (!byHunter && !WOUNDS.containsKey(animal.getUUID())) return true;
            makeCorpse(animal);
            return false;
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!(entity instanceof Animal animal) || !animal.hasAttached(Content.CORPSE)) return InteractionResult.PASS;
            boolean knife = player.getItemInHand(hand).is(Content.DAGGER);
            // leere Haupthand: Beute aufnehmen
            if (!knife && !(hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty())) return InteractionResult.FAIL;
            if (world instanceof ServerLevel level && player instanceof ServerPlayer hunter) {
                if (knife) skin(level, hunter, animal);
                else Carry.pickUp(level, hunter, animal);
            }
            return InteractionResult.SUCCESS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Animal animal && animal.hasAttached(Content.CORPSE)) CORPSES.add(animal);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CORPSES.clear();
            SKINNING.clear();
            WOUNDS.clear();
            STAMINA.clear();
            LAST_POS.clear();
        });

        ServerTickEvents.END_SERVER_TICK.register(Hunting::tick);
    }

    private static boolean huntable(Animal animal) {
        return !animal.isBaby() && !animal.hasAttached(Content.CORPSE)
                && !(animal instanceof TamableAnimal pet && pet.isTame());
    }

    private static void makeCorpse(Animal animal) {
        Wound wound = WOUNDS.remove(animal.getUUID());
        if (wound != null && wound.heartShot != null) award(wound.heartShot, "heartshot");
        animal.setHealth(1);
        animal.setInvulnerable(true);
        animal.setSilent(true);
        animal.setPersistenceRequired();
        animal.stopRiding();
        animal.ejectPassengers();
        animal.getNavigation().stop();
        animal.setAttached(Content.CORPSE, animal.level().getGameTime());
        CORPSES.add(animal);
    }

    /** Fell und Kopf; das Fleisch droppt wie beim normalen Tod. */
    private static void skin(ServerLevel level, ServerPlayer player, Animal animal) {
        if (!animal.isAlive() || !SKINNING.add(animal.getUUID())) return;
        String species = Content.species(animal);
        give(player, animal, Content.RUGS.get(species), "block.waidwerk.rug_of");
        give(player, animal, Content.HEADS.get(species), "block.waidwerk.head_of");
        level.playSound(null, animal.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0F, 0.8F);
        animal.setInvulnerable(false);
        CORPSES.remove(animal);
        award(player, "butcher");
        animal.hurtServer(level, level.damageSources().playerAttack(player), Float.MAX_VALUE);
        SKINNING.remove(animal.getUUID());
    }

    private static void give(ServerPlayer player, Animal animal, Item item, String nameKey) {
        ItemStack stack = new ItemStack(item);
        if (Content.species(animal).equals("other")) {
            stack.set(DataComponents.ITEM_NAME, Component.translatable(nameKey, animal.getType().getDescription()));
        }
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    static void track(Animal animal) {
        CORPSES.add(animal);
    }

    /** Advancements, die nur der Code ausloesen kann. */
    static void award(ServerPlayer player, String name) {
        var holder = ((ServerLevel) player.level()).getServer().getAdvancements().get(Content.id(name));
        if (holder != null) player.getAdvancements().award(holder, "done");
    }

    private static void tickCorpses() {
        for (Animal a : new ArrayList<>(CORPSES)) {
            if (a.isRemoved()) {
                CORPSES.remove(a);
            } else if (a.hasAttached(Content.HUNG)) {
                // Kette weg: runterfallen
                if (!Carry.isChain(a.level(), BlockPos.of(a.getAttachedOrThrow(Content.HUNG)))) {
                    a.removeAttached(Content.HUNG);
                    a.setNoGravity(false);
                    a.setNoAi(false);
                    a.setAttached(Content.CORPSE, a.level().getGameTime() - 40);
                }
            } else if (a.level().getGameTime() - a.getAttachedOrElse(Content.CORPSE, 0L) > CORPSE_LIFETIME) {
                CORPSES.remove(a);
                a.discard();
            } else if (!a.isNoAi() && (a.onGround() || a.isInWater())) {
                a.setNoAi(true); // erst wenn sie liegt, sonst haengt sie in der Luft
            }
        }
    }

    private static void arrowHit(Animal animal, AbstractArrow arrow) {
        Vec3 from = arrow.position();
        Vec3 to = from.add(arrow.getDeltaMovement().normalize().scale(animal.getBbWidth() + 4));
        AABB box = animal.getBoundingBox().inflate(0.3);
        Vec3 hit = box.clip(from, to).orElse(from);
        Vec3 dir = arrow.getDeltaMovement().normalize();
        double radius = Math.max(0.3, animal.getBbWidth() * 0.35);

        // Abstand der Flugbahn zum Punkt, damit auch Treffer "durch" den Koerper zaehlen
        if (Zones.red(animal, animal.position(), animal.yBodyRot).stream().anyMatch(p -> distance(p, hit, dir) < radius)) {
            bleed(animal, 20 * 2, 1000F); // tot nach 1 Sekunde
            Wound wound = WOUNDS.get(animal.getUUID());
            if (wound != null && arrow.getOwner() instanceof ServerPlayer shooter) wound.heartShot = shooter;
        } else if (Zones.yellow(animal, animal.position(), animal.yBodyRot).stream().anyMatch(p -> distance(p, hit, dir) < radius)) {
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
        tickCorpses();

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
            if (drawing) stamina -= focus ? 0.45F : 0.3F;
            else if (focus) stamina -= 0.12F;
            else if (hunting && player.isSprinting()) stamina -= 0.15F;
            else stamina += 1.2F;
            stamina = Math.clamp(stamina, 0, MAX_STAMINA);
            STAMINA.put(id, stamina);
            if (drawing && stamina <= 0) player.stopUsingItem(); // Arm gibt nach
            sync(player, Content.STAMINA, (int) stamina);

            Vec3 last = LAST_POS.put(id, player.position());
            double moved = last == null ? 0 : last.distanceTo(player.position());
            int noise = moved < 0.01 ? 0 : player.isShiftKeyDown() ? 3 : player.isSprinting() ? 20 : 10;

            if (!hunting || player.isCreative() || player.isSpectator()) noise = 0;
            if (time % 10 == 0 && noise > 0) scare(level, player, noise);

            sync(player, Content.NOISE, noise == 0 ? 0 : noise <= 3 ? 1 : noise <= 10 ? 2 : 3);
        }
    }

    private static void sync(ServerPlayer player, AttachmentType<Integer> type, int value) {
        if (!Integer.valueOf(value).equals(player.getAttached(type))) player.setAttached(type, value);
    }

    private static void scare(ServerLevel level, ServerPlayer player, int radius) {
        for (Animal a : level.getEntitiesOfClass(Animal.class, player.getBoundingBox().inflate(radius),
                a -> !a.hasAttached(Content.CORPSE) && a.distanceTo(player) <= radius)) {
            Vec3 away = DefaultRandomPos.getPosAway(a, 16, 7, player.position());
            if (away != null) a.getNavigation().moveTo(away.x, away.y, away.z, 1.5);
        }
    }
}
