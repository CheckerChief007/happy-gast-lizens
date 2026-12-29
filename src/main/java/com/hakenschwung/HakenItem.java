package com.hakenschwung;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Rechtsklick: Block = hinziehen, Mob = herreißen, nochmal = loslassen. */
final class HakenItem extends Item {
	private final double reichweite;
	private final double tempo;

	HakenItem(Properties properties, double reichweite, double tempo) {
		super(properties);
		this.reichweite = reichweite;
		this.tempo = tempo;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		Hakenschwung.Flug f = Hakenschwung.flug(p);
		if (f.anker != null) {
			f.anker = null;
			Vec3 v = f.schwung.scale(1.15);
			Hakenschwung.schubsen(p, new Vec3(v.x, v.y + 0.35, v.z));
			ton(server, p, 1.6f);
			return InteractionResult.SUCCESS;
		}

		Vec3 auge = p.getEyePosition();
		Vec3 ende = auge.add(p.getViewVector(1).scale(reichweite));
		BlockHitResult block = server.clip(new ClipContext(auge, ende, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 grenze = block.getType() == HitResult.Type.MISS ? ende : block.getLocation();

		LivingEntity ziel = null;
		double beste = auge.distanceToSqr(grenze);
		for (LivingEntity e : server.getEntitiesOfClass(LivingEntity.class,
				p.getBoundingBox().expandTowards(grenze.subtract(auge)).inflate(1), e -> e != p && e.isAlive())) {
			Vec3 treffer = e.getBoundingBox().inflate(0.35).clip(auge, grenze).orElse(null);
			if (treffer != null && auge.distanceToSqr(treffer) < beste) {
				beste = auge.distanceToSqr(treffer);
				ziel = e;
			}
		}

		if (ziel != null) {
			Vec3 weg = p.position().subtract(ziel.position());
			Vec3 v = weg.normalize().scale(Math.min(2.4, 0.35 + weg.length() * 0.11));
			ziel.setDeltaMovement(v.x, v.y + 0.35, v.z);
			ziel.hurtMarked = true;
			Hakenschwung.seil(server, auge.add(0, -0.4, 0), ziel.position().add(0, ziel.getBbHeight() / 2, 0));
			p.getCooldowns().addCooldown(p.getItemInHand(hand), 16);
		} else if (block.getType() != HitResult.Type.MISS) {
			f.anker = block.getLocation();
			f.tempo = tempo;
			f.ticks = 0;
			f.fallTempo = 0;
			f.bodenTicks = 0;
			// Vom Boden abheben, sonst bremst die Reibung.
			if (p.onGround()) {
				Hakenschwung.schubsen(p, new Vec3(0, 0.45, 0));
			}
		} else {
			return InteractionResult.FAIL;
		}
		ton(server, p, 1.0f);
		return InteractionResult.SUCCESS;
	}

	private static void ton(ServerLevel level, ServerPlayer p, float hoehe) {
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0f, hoehe);
	}
}
