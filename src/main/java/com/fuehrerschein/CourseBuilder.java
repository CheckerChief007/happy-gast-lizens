package com.fuehrerschein;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Baut die Flugparcours hoch in der Luft der Oberwelt als geschlossene Glasröhren mit Kurven und Steigungen.
 * In der Röhre hängen kreisrunde Tore (Scheibe mit rundem, leuchtend umrahmtem Loch), durch die man fliegen muss.
 * Am Ende liegt ein goldener Zielring. Es gibt zwei Kurse: einen großzügigen für den Happy Ghast und einen
 * engeren, schwierigeren für die Elytra. Jeder Kurs wird pro Serverstart einmal (idempotent) gebaut.
 */
final class CourseBuilder {
	static final int BASE_Y = 275;
	private static final double CENTER_Y = BASE_Y + 1.5;

	/** Strecken-Abschnitte: {Länge in Blöcken, Drehung pro Block in Grad (Gieren), Neigungsänderung pro Block in Grad}. */
	private static final double[][] GHAST_SEGMENTS = {
			{60, 0, 0},
			{75, 1.2, 0}, // Rechtskurve, 90 Grad
			{20, 0, 0.5}, // steigt auf 10 Grad
			{30, 0, 0},
			{20, 0, -0.5}, // wieder waagerecht
			{40, 0, 0},
			{90, -1.0, 0}, // Linkskurve, 90 Grad
			{20, 0, -0.5}, // sinkt auf -10 Grad
			{30, 0, 0},
			{20, 0, 0.5}, // wieder waagerecht
			{40, 0, 0},
			{60, 1.5, 0}, // enge Rechtskurve, 90 Grad
			{40, 0, 0},
	}; // Gesamtlänge 545

	private static final int[] GHAST_GATES = {50, 100, 150, 200, 250, 300, 350, 400, 450, 500};
	/** Versatz des Lochs aus der Röhrenmitte (seitlich, nach oben) je Tor. */
	private static final double[][] GHAST_OFFSETS = {
			{0, 0}, {3, 2}, {-3, -2}, {2, -3}, {-4, 1}, {4, 0}, {0, 3}, {-2, -3}, {3, 3}, {-3, 2},
	};

	private static final double[][] ELYTRA_SEGMENTS = {
			{40, 0, 0},
			{20, 0, -0.15}, // sanftes Gefälle (-3 Grad)
			{50, 0, 0},
			{60, -0.9, 0}, // Linkskurve, 54 Grad
			{50, 0, 0},
			{20, 0, 0.55}, // kleiner Anstieg (+8 Grad), hier braucht man Raketen
			{30, 0, 0},
			{20, 0, -0.65}, // wieder Gefälle (-5 Grad)
			{40, 0, 0},
			{60, 1.0, 0}, // Rechtskurve, 60 Grad
			{40, 0, 0},
			{50, -1.0, 0}, // Linkskurve, 50 Grad
	}; // Gesamtlänge 480

	private static final int[] ELYTRA_GATES = {40, 75, 110, 145, 180, 215, 250, 285, 320, 355, 395, 440};
	private static final double[][] ELYTRA_OFFSETS = {
			{0, 0}, {3, 2}, {-3, -1}, {2, -3}, {-4, 1}, {4, 2}, {0, 3}, {-3, -3}, {3, -2}, {-2, 3}, {3, 0}, {-3, -2},
	};

	static final CourseBuilder GHAST = new CourseBuilder(100_000, 100_000, 12.0, 10.7, 5.5, 1.3, 12, 15, 545,
			GHAST_SEGMENTS, GHAST_GATES, GHAST_OFFSETS, 22.0);
	static final CourseBuilder ELYTRA = new CourseBuilder(100_000, 102_000, 10.0, 8.8, 3.6, 1.0, 12, 15, 480,
			ELYTRA_SEGMENTS, ELYTRA_GATES, ELYTRA_OFFSETS, 20.0);

	private final int startX;
	private final int startZ;
	private final double rOut; // Außenradius der Röhre
	private final double rIn; // Innenradius (Wand ist etwa 1,3 Blöcke dick)
	private final double holeR; // Radius des Lochs im Tor
	private final double frameW; // Breite des leuchtenden Rahmens
	private final int prelude; // Röhre reicht so weit hinter den Start
	private final int tail; // Röhre reicht so weit hinter das Ziel
	private final int finishDist; // Abstand Start -> Ziel entlang der Strecke
	private final double[][] segments;
	private final int[] gateDist;
	private final double[][] gateOffset;
	private final double nearStartRadius;

	private double[][] pts; // je Punkt: x, y, z, dirX, dirY, dirZ
	private boolean built = false;

	private CourseBuilder(int startX, int startZ, double rOut, double rIn, double holeR, double frameW, int prelude,
			int tail, int finishDist, double[][] segments, int[] gateDist, double[][] gateOffset, double nearStartRadius) {
		this.startX = startX;
		this.startZ = startZ;
		this.rOut = rOut;
		this.rIn = rIn;
		this.holeR = holeR;
		this.frameW = frameW;
		this.prelude = prelude;
		this.tail = tail;
		this.finishDist = finishDist;
		this.segments = segments;
		this.gateDist = gateDist;
		this.gateOffset = gateOffset;
		this.nearStartRadius = nearStartRadius;
	}

	static CourseBuilder forType(String type) {
		return Fuehrerschein.TYPE_ELYTRA.equals(type) ? ELYTRA : GHAST;
	}

	/** Beim Start einer (anderen) Welt muss alles neu gebaut werden. */
	static void resetAll() {
		GHAST.resetBuilt();
		ELYTRA.resetBuilt();
	}

	private synchronized void resetBuilt() {
		built = false;
	}

	int startX() {
		return startX;
	}

	int startZ() {
		return startZ;
	}

	synchronized void ensureBuilt(ServerLevel level) {
		if (built) {
			return;
		}
		initPath();
		buildTube(level);
		buildPlatform(level);
		for (int g = 0; g < gateDist.length; g++) {
			buildGate(level, prelude + gateDist[g], gateOffset[g], g);
		}
		buildFinishRing(level, prelude + finishDist);
		built = true;
	}

	/** Liegt der Punkt in der Nähe des Starts (dort zählen Berührungen nicht)? */
	boolean nearStart(double x, double y, double z) {
		double dx = x - (startX + 0.5);
		double dy = y - CENTER_Y;
		double dz = z - (startZ + 0.5);
		return dx * dx + dy * dy + dz * dz < nearStartRadius * nearStartRadius;
	}

	/** Steht der Punkt auf der Startplattform? */
	boolean onStartPlatform(double x, double z) {
		return Math.abs(x - (startX + 0.5)) < 5.5 && Math.abs(z - (startZ + 0.5)) < 5.5;
	}

	/** Hat der Punkt das Ziel erreicht? */
	synchronized boolean atFinish(double x, double y, double z) {
		if (pts == null) {
			return false;
		}
		double[] f = pts[prelude + finishDist];
		double dx = x - f[0];
		double dy = y - f[1];
		double dz = z - f[2];
		return dx * dx + dy * dy + dz * dz < 8.0 * 8.0;
	}

	// ------------------------------------------------------------------ Pfad

	private void initPath() {
		List<double[]> list = new ArrayList<>();
		double[] st = {startX + 0.5 - prelude, CENTER_Y, startZ + 0.5, 0.0, 0.0}; // x, y, z, Gieren, Neigung
		for (int i = 0; i < prelude; i++) {
			step(list, st, 0, 0);
		}
		for (double[] seg : segments) {
			int len = (int) seg[0];
			for (int i = 0; i < len; i++) {
				step(list, st, seg[1], seg[2]);
			}
		}
		for (int i = 0; i < tail; i++) {
			step(list, st, 0, 0);
		}
		pts = list.toArray(new double[0][]);
	}

	private static void step(List<double[]> out, double[] st, double dYaw, double dPitch) {
		st[3] += dYaw;
		st[4] += dPitch;
		double yr = Math.toRadians(st[3]);
		double pr = Math.toRadians(st[4]);
		double dx = Math.cos(pr) * Math.cos(yr);
		double dy = Math.sin(pr);
		double dz = Math.cos(pr) * Math.sin(yr);
		out.add(new double[] {st[0], st[1], st[2], dx, dy, dz});
		st[0] += dx;
		st[1] += dy;
		st[2] += dz;
	}

	// ------------------------------------------------------------------ Bauteile

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, 2);
	}

	private void buildTube(ServerLevel level) {
		Set<Long> outer = new HashSet<>();
		Set<Long> inner = new HashSet<>();
		int r = (int) Math.ceil(rOut) + 1;
		for (int i = 0; i < pts.length; i += 2) {
			double px = pts[i][0];
			double py = pts[i][1];
			double pz = pts[i][2];
			int cx = (int) Math.floor(px);
			int cy = (int) Math.floor(py);
			int cz = (int) Math.floor(pz);
			for (int dx = -r; dx <= r; dx++) {
				for (int dy = -r; dy <= r; dy++) {
					for (int dz = -r; dz <= r; dz++) {
						int bx = cx + dx;
						int by = cy + dy;
						int bz = cz + dz;
						double ex = bx + 0.5 - px;
						double ey = by + 0.5 - py;
						double ez = bz + 0.5 - pz;
						double d2 = ex * ex + ey * ey + ez * ez;
						if (d2 <= rOut * rOut) {
							long key = BlockPos.asLong(bx, by, bz);
							outer.add(key);
							if (d2 < rIn * rIn) {
								inner.add(key);
							}
						}
					}
				}
			}
		}
		BlockState glass = Blocks.GLASS.defaultBlockState();
		for (long key : outer) {
			if (!inner.contains(key)) {
				level.setBlock(BlockPos.of(key), glass, 2);
			}
		}
	}

	private void buildPlatform(ServerLevel level) {
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				BlockState state = (dx == 0 && dz == 0) ? gold : stone;
				set(level, startX + dx, BASE_Y - 1, startZ + dz, state);
			}
		}
	}

	/** Baut ein rundes Tor: eine Scheibe quer zur Röhre mit rundem Loch und leuchtendem Rahmen. */
	private void buildGate(ServerLevel level, int index, double[] offset, int gateNumber) {
		double[] p = pts[index];
		double dX = p[3];
		double dY = p[4];
		double dZ = p[5];

		// Querachsen: u waagerecht, v nach oben
		double ul = Math.sqrt(dX * dX + dZ * dZ);
		double ux = -dZ / ul;
		double uz = dX / ul;
		double vx = -uz * dY;
		double vy = uz * dX - ux * dZ;
		double vz = ux * dY;

		double offX = ux * offset[0] + vx * offset[1];
		double offY = vy * offset[1];
		double offZ = uz * offset[0] + vz * offset[1];

		BlockState wall = (gateNumber % 2 == 0)
				? Blocks.CONCRETE.white().defaultBlockState()
				: Blocks.CONCRETE.orange().defaultBlockState();
		BlockState frame = Blocks.SEA_LANTERN.defaultBlockState();

		int r = (int) Math.ceil(rOut) + 1;
		int cx = (int) Math.floor(p[0]);
		int cy = (int) Math.floor(p[1]);
		int cz = (int) Math.floor(p[2]);
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					int bx = cx + dx;
					int by = cy + dy;
					int bz = cz + dz;
					double ex = bx + 0.5 - p[0];
					double ey = by + 0.5 - p[1];
					double ez = bz + 0.5 - p[2];
					double along = ex * dX + ey * dY + ez * dZ;
					if (Math.abs(along) > 0.9) {
						continue;
					}
					double qx = ex - along * dX;
					double qy = ey - along * dY;
					double qz = ez - along * dZ;
					if (qx * qx + qy * qy + qz * qz > rOut * rOut) {
						continue;
					}
					double hx = qx - offX;
					double hy = qy - offY;
					double hz = qz - offZ;
					double hd = Math.sqrt(hx * hx + hy * hy + hz * hz);
					if (hd <= holeR) {
						continue; // Loch
					}
					set(level, bx, by, bz, hd <= holeR + frameW ? frame : wall);
				}
			}
		}
	}

	/** Goldener Ring am Ziel (nur Dekoration, man fliegt hindurch). */
	private void buildFinishRing(ServerLevel level, int index) {
		double[] p = pts[index];
		double dX = p[3];
		double dY = p[4];
		double dZ = p[5];
		double ringIn = rOut - 3.0;
		BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
		int r = (int) Math.ceil(rOut) + 1;
		int cx = (int) Math.floor(p[0]);
		int cy = (int) Math.floor(p[1]);
		int cz = (int) Math.floor(p[2]);
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					int bx = cx + dx;
					int by = cy + dy;
					int bz = cz + dz;
					double ex = bx + 0.5 - p[0];
					double ey = by + 0.5 - p[1];
					double ez = bz + 0.5 - p[2];
					double along = ex * dX + ey * dY + ez * dZ;
					if (Math.abs(along) > 0.9) {
						continue;
					}
					double qx = ex - along * dX;
					double qy = ey - along * dY;
					double qz = ez - along * dZ;
					double pl = Math.sqrt(qx * qx + qy * qy + qz * qz);
					if (pl >= ringIn && pl <= ringIn + 1.5) {
						set(level, bx, by, bz, gold);
					}
				}
			}
		}
	}
}
