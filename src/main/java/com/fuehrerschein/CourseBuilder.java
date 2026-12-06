package com.fuehrerschein;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Baut den Flugparcours hoch in der Luft der Oberwelt: eine Startplattform und mehrere Waende
 * mit je einem 9x9-Loch (leuchtend umrahmt), durch die man hindurchfliegen muss. Wird bei jedem Serverstart
 * einmal (idempotent) neu gebaut.
 */
final class CourseBuilder {
	static final int START_X = 100_000;
	static final int START_Z = 100_000;
	static final int BASE_Y = 270;
	static final int GATES = 10;
	static final int SPACING = 45;
	/** Abstand vom Start (in X), ab dem der Parcours als geschafft gilt. */
	static final int FINISH_DX = (GATES + 1) * SPACING;

	private static final int HALF = 11; // Wand ist 23x23
	private static final int HOLE_R = 4; // Loch ist 9x9
	private static final int[] OFFSET_Z = {0, 5, -5, 3, -6, 6, -3, 0, 5, -4};
	private static final int[] OFFSET_Y = {0, 3, -3, 5, 0, -4, 4, -5, 2, 0};

	private static boolean built = false;

	private CourseBuilder() {
	}

	static synchronized void ensureBuilt(ServerLevel level) {
		if (built) {
			return;
		}
		buildPlatform(level);
		for (int g = 0; g < GATES; g++) {
			buildGate(level, g);
		}
		buildFinish(level);
		built = true;
	}

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, 2);
	}

	private static void buildPlatform(ServerLevel level) {
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				BlockState state = (dx == 0 && dz == 0) ? gold : stone;
				set(level, START_X + dx, BASE_Y - 1, START_Z + dz, state);
			}
		}
	}

	private static void buildGate(ServerLevel level, int gate) {
		int x = START_X + (gate + 1) * SPACING;
		int centerZ = START_Z + OFFSET_Z[gate];
		int centerY = BASE_Y + OFFSET_Y[gate];
		BlockState wall = (gate % 2 == 0)
				? Blocks.CONCRETE.white().defaultBlockState()
				: Blocks.CONCRETE.orange().defaultBlockState();
		BlockState frame = Blocks.SEA_LANTERN.defaultBlockState();

		for (int dz = -HALF; dz <= HALF; dz++) {
			for (int dy = -HALF; dy <= HALF; dy++) {
				int z = START_Z + dz;
				int y = BASE_Y + dy;
				int rz = Math.abs(z - centerZ);
				int ry = Math.abs(y - centerY);
				if (rz <= HOLE_R && ry <= HOLE_R) {
					continue; // Loch
				}
				boolean isFrame = rz <= HOLE_R + 1 && ry <= HOLE_R + 1;
				set(level, x, y, z, isFrame ? frame : wall);
			}
		}
	}

	private static void buildFinish(ServerLevel level) {
		int x = START_X + FINISH_DX;
		BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
		for (int dy = -12; dy <= 12; dy++) {
			set(level, x, BASE_Y + dy, START_Z - 12, gold);
			set(level, x, BASE_Y + dy, START_Z + 12, gold);
		}
	}
}
