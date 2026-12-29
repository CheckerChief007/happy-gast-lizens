package com.hakenschwung;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Schub in Blickrichtung, auch mitten in der Luft. */
final class DuesenItem extends Item {
	DuesenItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		Hakenschwung.Flug f = Hakenschwung.flug(p);
		f.anker = null;
		f.bodenTicks = 0;
		f.fallTempo = 0;
		Vec3 blick = p.getViewVector(1);
		Hakenschwung.schubsen(p, new Vec3(blick.x * 1.5, blick.y * 1.1 + 0.45, blick.z * 1.5));
		server.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.5, p.getZ(), 25, 0.2, 0.2, 0.2, 0.08);
		server.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0f, 1.0f);
		p.getCooldowns().addCooldown(p.getItemInHand(hand), 50);
		return InteractionResult.SUCCESS;
	}
}
