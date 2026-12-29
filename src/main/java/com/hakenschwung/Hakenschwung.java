package com.hakenschwung;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** Enterhaken-Action: zwei Haken, eine Schubdüse und eine Schockwelle bei der Landung. */
public class Hakenschwung implements ModInitializer {
	static Item HAKEN;
	static Item DIAMANT_HAKEN;
	static Item DUESE;

	/** Zustand pro Spieler. */
	static final class Flug {
		Vec3 anker; // null = Haken nicht fest
		double tempo;
		Vec3 letztePos;
		Vec3 schwung = Vec3.ZERO;
		int ticks;
		int bodenTicks;
		double fallTempo;
	}

	private static final Map<UUID, Flug> FLUEGE = new HashMap<>();
	private static final Set<String> BESCHENKT = new HashSet<>();
	private static Path datei;

	@Override
	public void onInitialize() {
		HAKEN = item("enterhaken", p -> new HakenItem(p.stacksTo(1), 40, 1.25));
		DIAMANT_HAKEN = item("diamant_enterhaken", p -> new HakenItem(p.stacksTo(1), 72, 1.9));
		DUESE = item("schubduese", p -> new DuesenItem(p.stacksTo(1)));

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			FLUEGE.clear();
			BESCHENKT.clear();
			datei = server.getWorldPath(LevelResource.ROOT).resolve("hakenschwung.txt");
			try {
				if (Files.exists(datei)) {
					BESCHENKT.addAll(Files.readAllLines(datei));
				}
			} catch (IOException e) {
				System.err.println("[hakenschwung] Konnte nicht laden: " + e);
			}
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> willkommen(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> FLUEGE.remove(handler.getPlayer().getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(Hakenschwung::tick);
	}

	private static Item item(String name, Function<Item.Properties, Item> bauen) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("hakenschwung", name));
		return Registry.register(BuiltInRegistries.ITEM, key, bauen.apply(new Item.Properties().setId(key)));
	}

	private static void willkommen(ServerPlayer p) {
		if (!BESCHENKT.add(p.getUUID().toString())) {
			return;
		}
		p.getInventory().add(new ItemStack(HAKEN));
		p.getInventory().add(new ItemStack(DUESE));
		p.sendSystemMessage(Component.literal("§6Hakenschwung! §fRechtsklick mit dem Enterhaken auf einen Block oder Mob. "
				+ "Nochmal Rechtsklick lässt los. Beim Runterfallen schleichen = Schockwelle."), false);
		try {
			Files.write(datei, BESCHENKT);
		} catch (IOException e) {
			System.err.println("[hakenschwung] Konnte nicht speichern: " + e);
		}
	}

	static Flug flug(ServerPlayer p) {
		return FLUEGE.computeIfAbsent(p.getUUID(), k -> {
			Flug f = new Flug();
			f.letztePos = p.position();
			return f;
		});
	}

	/** Setzt das Tempo des Spielers und schickt es an seinen Client. */
	static void schubsen(ServerPlayer p, Vec3 tempo) {
		p.setDeltaMovement(tempo);
		p.hurtMarked = true;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Flug f = FLUEGE.get(p.getUUID());
			if (f == null) {
				continue;
			}
			Vec3 pos = p.position();
			Vec3 bewegung = pos.subtract(f.letztePos);
			f.letztePos = pos;
			// Teleport (Portal, Tod, Befehl): abbrechen.
			if (!p.isAlive() || bewegung.lengthSqr() > 64) {
				FLUEGE.remove(p.getUUID());
				continue;
			}
			f.schwung = bewegung;
			f.ticks++;
			p.resetFallDistance();

			if (f.anker != null) {
				ziehen(p, f);
			} else {
				landen(p, f);
			}
		}
	}

	private static void ziehen(ServerPlayer p, Flug f) {
		boolean haelt = p.getMainHandItem().getItem() instanceof HakenItem || p.getOffhandItem().getItem() instanceof HakenItem;
		if (!haelt || f.ticks > 200) {
			f.anker = null;
			return;
		}
		Vec3 weg = f.anker.subtract(p.position().add(0, 1, 0));
		if (weg.length() < 2.0) {
			// Angekommen: kleiner Hüpfer, damit man über die Kante kommt.
			f.anker = null;
			schubsen(p, new Vec3(f.schwung.x * 0.3, 0.55, f.schwung.z * 0.3));
			return;
		}
		Vec3 neu = f.schwung.scale(0.72).add(weg.normalize().scale(f.tempo * 0.38));
		if (neu.length() > f.tempo) {
			neu = neu.normalize().scale(f.tempo);
		}
		schubsen(p, neu);
		seil((ServerLevel) p.level(), p.position().add(0, 1.1, 0), f.anker);
	}

	/** Nach dem Loslassen: auf die Landung warten, beim Schleichen mit Schockwelle. */
	private static void landen(ServerPlayer p, Flug f) {
		f.fallTempo = Math.min(f.fallTempo, f.schwung.y);
		boolean unten = p.onGround() || p.isInWater() || p.isPassenger() || p.isFallFlying();
		if (!unten) {
			f.bodenTicks = 0;
			if (p.isShiftKeyDown() && f.schwung.y < 0.1) {
				schubsen(p, new Vec3(f.schwung.x * 0.6, -1.6, f.schwung.z * 0.6));
			}
			return;
		}
		if (p.onGround() && p.isShiftKeyDown() && f.fallTempo < -1.0) {
			schockwelle(p, (float) Math.min(14, -f.fallTempo * 6));
		}
		f.fallTempo = 0;
		// Ein paar Ticks Puffer, damit direkt nach dem Start nicht sofort aufgeräumt wird.
		if (++f.bodenTicks > 10) {
			FLUEGE.remove(p.getUUID());
		}
	}

	private static void schockwelle(ServerPlayer p, float schaden) {
		ServerLevel level = (ServerLevel) p.level();
		level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.3, p.getZ(), 6, 1.5, 0.1, 1.5, 0);
		level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 60, 1.0, 0.1, 1.0, 0.25);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
		// Nur Gegner treffen, keine Haustiere, Dorfbewohner oder Tiere.
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(5, 2, 5),
				e -> e instanceof Enemy && e.isAlive())) {
			e.hurtServer(level, level.damageSources().playerAttack(p), schaden);
			Vec3 raus = e.position().subtract(p.position()).normalize();
			e.setDeltaMovement(raus.x * 0.9, 0.6, raus.z * 0.9);
			e.hurtMarked = true;
		}
	}

	static void seil(ServerLevel level, Vec3 von, Vec3 bis) {
		Vec3 weg = bis.subtract(von);
		int n = (int) Math.min(90, weg.length() / 0.8);
		for (int i = 1; i <= n; i++) {
			Vec3 q = von.add(weg.scale((double) i / n));
			level.sendParticles(ParticleTypes.CRIT, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
	}
}
