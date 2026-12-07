package com.fuehrerschein;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * Fuehrerschein-Mod (rein serverseitig): Wer ohne Lizenz auf einen Happy Ghast steigt oder mit der Elytra
 * fliegt, bekommt einen Dialog und muss einen Flugparcours mit weniger als 3 Fehlern schaffen.
 */
public class Fuehrerschein implements ModInitializer {
	public static final String TYPE_GHAST = "ghast";
	public static final String TYPE_ELYTRA = "elytra";

	private static final int MAX_ERRORS = 3;
	private static final int HIT_COOLDOWN_TICKS = 10;
	private static final int DIALOG_COOLDOWN_TICKS = 100;
	private static final int COURSE_ROCKETS = 10;

	/** Zusätzliches Tempo des Happy Ghast: +150 % im Parcours (= 2,5-faches Tempo), +25 % beim normalen Fliegen. */
	private static final double COURSE_SPEED_EXTRA = 1.5;
	private static final double NORMAL_SPEED_EXTRA = 0.25;

	private static final Licenses LICENSES = new Licenses();
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<UUID, Long> LAST_DIALOG = new HashMap<>();
	private static final Map<UUID, Double> BOOSTED = new HashMap<>();

	/** Zustand eines Spielers, der gerade den Parcours fliegt. */
	private static final class Session {
		final String type;
		final String tag;
		final CourseBuilder course;
		int errors = 0;
		long lastHitTick = 0;
		long startTick = 0;
		boolean awaitingChoice = false;
		boolean touching = false;

		double retX, retY, retZ;
		float retYRot, retXRot;
		String retDim;

		boolean swappedChest = false;
		ItemStack savedChest = ItemStack.EMPTY;
		boolean prevInvulnerable = false;

		/** Die eigenen Feuerwerksraketen des Spielers, die für den Elytra-Kurs weggelegt werden. */
		final List<Integer> stashSlots = new ArrayList<>();
		final List<ItemStack> stashStacks = new ArrayList<>();

		Session(String type, UUID id) {
			this.type = type;
			this.course = CourseBuilder.forType(type);
			this.tag = "fs" + id.toString().replace("-", "");
		}
	}

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) ->
				dispatcher.register(Commands.literal("fuehrerschein")
						.then(Commands.literal("start")
								.then(Commands.argument("typ", StringArgumentType.word())
										.executes(c -> cmdStart(c.getSource(), StringArgumentType.getString(c, "typ")))))
						.then(Commands.literal("neustart").executes(c -> cmdRestart(c.getSource())))
						.then(Commands.literal("abbrechen").executes(c -> cmdAbort(c.getSource())))
						.then(Commands.literal("status").executes(c -> cmdStatus(c.getSource())))
						.then(Commands.literal("zuruecksetzen").executes(c -> cmdReset(c.getSource())))));

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			LICENSES.load(server.getWorldPath(LevelResource.ROOT).resolve("fuehrerschein_lizenzen.txt"));
			// Statischer Zustand überlebt im Einzelspieler den Weltwechsel, deshalb hier zurücksetzen.
			CourseBuilder.resetAll();
			BOOSTED.clear();
			LAST_DIALOG.clear();
			SESSIONS.clear();
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				Session s = SESSIONS.get(p.getUUID());
				if (s != null) {
					endSession(server, p, s, false);
				}
			}
			SESSIONS.clear();
			BOOSTED.clear();
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer p = handler.getPlayer();
			Session s = SESSIONS.get(p.getUUID());
			if (s != null) {
				endSession(server, p, s, false);
			}
			LAST_DIALOG.remove(p.getUUID());
		});

		ServerTickEvents.END_SERVER_TICK.register(this::tick);
	}

	// ------------------------------------------------------------------ Tick

	private void tick(MinecraftServer server) {
		long now = server.getTickCount();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Session s = SESSIONS.get(p.getUUID());
			if (s == null) {
				checkLicense(server, p, now);
				applySpeed(server, p, false);
			} else {
				courseTick(server, p, s, now);
				if (SESSIONS.containsKey(p.getUUID())) {
					applySpeed(server, p, true);
				}
			}
		}
	}

	private void checkLicense(MinecraftServer server, ServerPlayer p, long now) {
		Entity vehicle = p.getVehicle();
		String need = null;
		if (vehicle instanceof HappyGhast) {
			need = TYPE_GHAST;
		} else if (p.isFallFlying()) {
			need = TYPE_ELYTRA;
		}
		if (need == null || LICENSES.has(p.getUUID(), need)) {
			return;
		}

		if (need.equals(TYPE_GHAST)) {
			p.stopRiding();
		} else {
			p.stopFallFlying();
		}

		long last = LAST_DIALOG.getOrDefault(p.getUUID(), -1000L);
		if (now - last >= DIALOG_COOLDOWN_TICKS) {
			LAST_DIALOG.put(p.getUUID(), now);
			String what = need.equals(TYPE_GHAST) ? "Happy Ghast" : "Elytra";
			showDialog(server, p,
					"Führerschein erforderlich",
					"Du hast den Führerschein für " + what + " noch nicht gemacht. Bestehe den Flugparcours mit weniger als "
							+ MAX_ERRORS + " Fehlern, dann darfst du fliegen.",
					"Führerschein machen", "fuehrerschein start " + need,
					"Später", "fuehrerschein status");
		}
	}

	private void courseTick(MinecraftServer server, ServerPlayer p, Session s, long now) {
		if (s.awaitingChoice) {
			return;
		}
		Entity mover = p.getVehicle() != null ? p.getVehicle() : p;
		double mx = mover.getX();
		double my = mover.getY();
		double mz = mover.getZ();

		if (s.course.atFinish(mx, my, mz)) {
			finish(server, p, s);
			return;
		}

		// Ghast-Kurs: Wenn der Spieler absteigt, Ghast neu setzen (ohne Fehler).
		if (s.type.equals(TYPE_GHAST) && p.getVehicle() == null && now - s.startTick > 40) {
			spawnAtStart(server, p, s);
			s.startTick = now;
			return;
		}

		// Aus der Röhre gefallen -> Fehler und zurück zum Start.
		if (my < CourseBuilder.BASE_Y - 70) {
			addError(server, p, s, now, true);
			return;
		}

		// Elytra-Kurs: Gelandet (nicht auf der Startplattform) heißt, der Versuch ist vorbei -> Fehler und zurück zum Start.
		if (s.type.equals(TYPE_ELYTRA) && now - s.startTick > 20 && p.onGround()
				&& !s.course.onStartPlatform(p.getX(), p.getZ())) {
			addError(server, p, s, now, true);
			return;
		}

		// Berührung mit Tor oder Röhrenwand: Prüfung der Hitbox gegen Blöcke (nicht direkt am Start).
		boolean touching = !s.course.nearStart(mx, my, mz) && touchesCourse(mover);
		if (touching && !s.touching && now - s.lastHitTick >= HIT_COOLDOWN_TICKS) {
			addError(server, p, s, now, false);
		}
		s.touching = touching;
	}

	/** Berührt die (leicht vergrößerte) Hitbox einen Block? Im Parcours ist alles außer Luft Teil des Kurses. */
	private static boolean touchesCourse(Entity e) {
		AABB box = e.getBoundingBox().inflate(0.12);
		int x0 = Mth.floor(box.minX);
		int x1 = Mth.floor(box.maxX);
		int y0 = Mth.floor(box.minY);
		int y1 = Mth.floor(box.maxY);
		int z0 = Mth.floor(box.minZ);
		int z1 = Mth.floor(box.maxZ);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					pos.set(x, y, z);
					if (!e.level().getBlockState(pos).isAir()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private void addError(MinecraftServer server, ServerPlayer p, Session s, long now, boolean resetToStart) {
		s.errors++;
		s.lastHitTick = now;
		p.sendSystemMessage(Component.literal("Fehler " + s.errors + " von " + MAX_ERRORS), true);

		if (s.errors >= MAX_ERRORS) {
			s.awaitingChoice = true;
			spawnAtStart(server, p, s);
			// Ghast/Spieler bleiben am Start stehen, bis der Spieler entscheidet.
			showDialog(server, p,
					"Durchgefallen",
					"Du hast " + MAX_ERRORS + " Fehler gemacht. Möchtest du es noch einmal versuchen?",
					"Neu starten", "fuehrerschein neustart",
					"Abbrechen", "fuehrerschein abbrechen");
		} else if (resetToStart) {
			spawnAtStart(server, p, s);
			s.startTick = now;
		}
	}

	private void finish(MinecraftServer server, ServerPlayer p, Session s) {
		LICENSES.grant(p.getUUID(), s.type);
		String type = s.type;
		int errors = s.errors;
		endSession(server, p, s, true);
		String what = type.equals(TYPE_GHAST) ? "Happy Ghast" : "Elytra";
		p.sendSystemMessage(Component.literal("Bestanden! Mit " + errors + " Fehler(n) hast du den Führerschein für "
				+ what + " geschafft. Du darfst jetzt fliegen."
				+ (type.equals(TYPE_ELYTRA) ? " Übrige Raketen gehören dir, deine alten bekommst du zurück." : "")));
	}

	// ------------------------------------------------------------------ Tempo

	/** Stellt das Tempo des Happy Ghast ein, auf dem der Spieler sitzt: im Parcours 2,5-fach, sonst +25 %. */
	private static void applySpeed(MinecraftServer server, ServerPlayer p, boolean inCourse) {
		Entity v = p.getVehicle();
		if (!(v instanceof HappyGhast)) {
			return;
		}
		double extra = inCourse ? COURSE_SPEED_EXTRA : NORMAL_SPEED_EXTRA;
		Double current = BOOSTED.get(v.getUUID());
		if (current != null && Double.compare(current, extra) == 0) {
			return;
		}
		String id = v.getUUID().toString();
		run(server, "attribute " + id + " minecraft:flying_speed modifier remove fuehrerschein:boost");
		run(server, "attribute " + id + " minecraft:flying_speed modifier add fuehrerschein:boost " + extra
				+ " add_multiplied_total");
		BOOSTED.put(v.getUUID(), extra);
	}

	// ------------------------------------------------------------------ Befehle

	private int cmdStart(CommandSourceStack src, String type) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		type = type.toLowerCase(Locale.ROOT);
		if (!type.equals(TYPE_GHAST) && !type.equals(TYPE_ELYTRA)) {
			src.sendFailure(Component.literal("Unbekannter Typ. Erlaubt: ghast, elytra"));
			return 0;
		}
		if (LICENSES.has(p.getUUID(), type)) {
			src.sendSuccess(() -> Component.literal("Du hast diesen Führerschein schon."), false);
			return 1;
		}
		MinecraftServer server = src.getServer();
		Session existing = SESSIONS.get(p.getUUID());
		if (existing != null) {
			endSession(server, p, existing, false);
		}
		startSession(server, p, type);
		return 1;
	}

	private int cmdRestart(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		Session s = SESSIONS.get(p.getUUID());
		if (s == null) {
			src.sendFailure(Component.literal("Du fliegst gerade keinen Parcours."));
			return 0;
		}
		s.errors = 0;
		s.awaitingChoice = false;
		s.startTick = src.getServer().getTickCount();
		spawnAtStart(src.getServer(), p, s);
		return 1;
	}

	private int cmdAbort(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		Session s = SESSIONS.get(p.getUUID());
		if (s == null) {
			src.sendFailure(Component.literal("Du fliegst gerade keinen Parcours."));
			return 0;
		}
		endSession(src.getServer(), p, s, false);
		src.sendSuccess(() -> Component.literal("Parcours abgebrochen."), false);
		return 1;
	}

	private int cmdStatus(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		boolean g = LICENSES.has(p.getUUID(), TYPE_GHAST);
		boolean e = LICENSES.has(p.getUUID(), TYPE_ELYTRA);
		src.sendSuccess(() -> Component.literal("Führerschein Happy Ghast: " + (g ? "ja" : "nein")
				+ " | Elytra: " + (e ? "ja" : "nein")), false);
		return 1;
	}

	private int cmdReset(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		LICENSES.clear(p.getUUID());
		src.sendSuccess(() -> Component.literal("Deine Führerscheine wurden zurückgesetzt (zum Testen)."), false);
		return 1;
	}

	// ------------------------------------------------------------------ Session

	private void startSession(MinecraftServer server, ServerPlayer p, String type) {
		Session s = new Session(type, p.getUUID());
		s.startTick = server.getTickCount();

		s.retX = p.getX();
		s.retY = p.getY();
		s.retZ = p.getZ();
		s.retYRot = p.getYRot();
		s.retXRot = p.getXRot();
		s.retDim = dimensionOf(p);
		s.prevInvulnerable = p.isInvulnerable();

		s.course.ensureBuilt(server.overworld());

		p.setInvulnerable(true);
		if (type.equals(TYPE_ELYTRA)) {
			ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
			if (!chest.is(Items.ELYTRA)) {
				s.swappedChest = true;
				s.savedChest = chest.copy();
				p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
			}
			// Alle eigenen Feuerwerksraketen weglegen; es gibt nur die 10 Raketen aus dem Kurs.
			Inventory inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack it = inv.getItem(i);
				if (it.is(Items.FIREWORK_ROCKET)) {
					s.stashSlots.add(i);
					s.stashStacks.add(it.copy());
					inv.setItem(i, ItemStack.EMPTY);
				}
			}
		}

		SESSIONS.put(p.getUUID(), s);
		spawnAtStart(server, p, s);
		String hint = type.equals(TYPE_ELYTRA)
				? " Du hast " + COURSE_ROCKETS + " Raketen (Stufe 2), damit musst du es schaffen."
				: "";
		p.sendSystemMessage(Component.literal("Parcours gestartet! Fliege durch die Löcher der Tore. "
				+ "Bei " + MAX_ERRORS + " Fehlern ist der Versuch vorbei." + hint));
	}

	private void spawnAtStart(MinecraftServer server, ServerPlayer p, Session s) {
		s.touching = false;
		String n = name(p);
		double x = s.course.startX() + 0.5;
		double z = s.course.startZ() + 0.5;
		double y = CourseBuilder.BASE_Y;

		run(server, "kill @e[tag=" + s.tag + "]");
		run(server, "execute in minecraft:overworld run tp " + n + " " + fmt(x) + " " + fmt(y) + " " + fmt(z) + " -90 0");

		if (s.type.equals(TYPE_GHAST) && !s.awaitingChoice) {
			run(server, "execute in minecraft:overworld run summon minecraft:happy_ghast " + fmt(x) + " " + fmt(y) + " " + fmt(z)
					+ " {Tags:[\"" + s.tag + "\"],equipment:{body:{id:\"minecraft:white_harness\",count:1}},"
					+ "drop_chances:{body:0.0f}}");
			run(server, "ride " + n + " mount @e[tag=" + s.tag + ",limit=1]");
		}

		if (s.type.equals(TYPE_ELYTRA) && !s.awaitingChoice) {
			// Bei jedem Start/Neustart wieder genau 10 frische Raketen (Antriebsstufe 2).
			run(server, "clear " + n + " minecraft:firework_rocket[minecraft:custom_data~{fs:1b}]");
			run(server, "give " + n + " minecraft:firework_rocket[minecraft:fireworks={flight_duration:2b},"
					+ "minecraft:custom_data={fs:1b}] " + COURSE_ROCKETS);
		}
	}

	/**
	 * Beendet den Parcours: räumt auf, gibt die eigenen Raketen zurück und teleportiert zurück.
	 *
	 * @param keepCourseRockets true bei bestandenem Kurs: übrige Kurs-Raketen darf der Spieler behalten
	 */
	private void endSession(MinecraftServer server, ServerPlayer p, Session s, boolean keepCourseRockets) {
		SESSIONS.remove(p.getUUID());
		run(server, "kill @e[tag=" + s.tag + "]");
		p.setInvulnerable(s.prevInvulnerable);
		if (s.swappedChest) {
			p.setItemSlot(EquipmentSlot.CHEST, s.savedChest);
		}
		if (s.type.equals(TYPE_ELYTRA)) {
			if (!keepCourseRockets) {
				run(server, "clear " + name(p) + " minecraft:firework_rocket[minecraft:custom_data~{fs:1b}]");
			}
			// Eigene Raketen zurückgeben (zuerst in den ursprünglichen Platz, sonst irgendwohin, sonst auf den Boden).
			Inventory inv = p.getInventory();
			for (int k = 0; k < s.stashStacks.size(); k++) {
				int slot = s.stashSlots.get(k);
				ItemStack st = s.stashStacks.get(k);
				if (inv.getItem(slot).isEmpty()) {
					inv.setItem(slot, st);
				} else if (!inv.add(st)) {
					p.drop(st, false);
				}
			}
		}
		run(server, "execute in " + s.retDim + " run tp " + name(p) + " " + fmt(s.retX) + " " + fmt(s.retY) + " "
				+ fmt(s.retZ) + " " + fmt(s.retYRot) + " " + fmt(s.retXRot));
	}

	// ------------------------------------------------------------------ Helfer

	private static String name(ServerPlayer p) {
		return p.getName().getString();
	}

	private static String fmt(double v) {
		return String.format(Locale.ROOT, "%.3f", v);
	}

	private static String dimensionOf(ServerPlayer p) {
		if (p.level().dimension() == Level.NETHER) {
			return "minecraft:the_nether";
		}
		if (p.level().dimension() == Level.END) {
			return "minecraft:the_end";
		}
		return "minecraft:overworld";
	}

	/** Führt einen Befehl mit Server-Rechten aus, ohne Chat-Ausgabe. */
	private static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
	}

	private static void showDialog(MinecraftServer server, ServerPlayer p, String title, String text,
			String yesLabel, String yesCommand, String noLabel, String noCommand) {
		String snbt = "{type:\"minecraft:confirmation\",title:\"" + title + "\",pause:false,"
				+ "body:{type:\"minecraft:plain_message\",contents:\"" + text + "\"},"
				+ "yes:{label:\"" + yesLabel + "\",action:{type:\"run_command\",command:\"" + yesCommand + "\"}},"
				+ "no:{label:\"" + noLabel + "\",action:{type:\"run_command\",command:\"" + noCommand + "\"}}}";
		run(server, "dialog show " + name(p) + " " + snbt);
	}
}
