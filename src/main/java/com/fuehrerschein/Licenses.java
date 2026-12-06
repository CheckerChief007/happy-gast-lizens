package com.fuehrerschein;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Speichert pro Spieler, welche Fuehrerscheine er hat. Datei im Weltordner, eine Zeile pro Lizenz: "uuid:typ". */
final class Licenses {
	private final Map<UUID, Set<String>> map = new HashMap<>();
	private Path file;

	void load(Path file) {
		this.file = file;
		map.clear();
		if (!Files.exists(file)) {
			return;
		}
		try {
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String[] parts = line.trim().split(":");
				if (parts.length != 2) {
					continue;
				}
				try {
					map.computeIfAbsent(UUID.fromString(parts[0]), k -> new HashSet<>()).add(parts[1]);
				} catch (IllegalArgumentException ignored) {
					// kaputte Zeile ueberspringen
				}
			}
		} catch (IOException e) {
			System.err.println("[fuehrerschein] Konnte Lizenzen nicht laden: " + e);
		}
	}

	private void save() {
		if (file == null) {
			return;
		}
		List<String> lines = new ArrayList<>();
		for (Map.Entry<UUID, Set<String>> e : map.entrySet()) {
			for (String type : e.getValue()) {
				lines.add(e.getKey() + ":" + type);
			}
		}
		try {
			Files.write(file, lines, StandardCharsets.UTF_8);
		} catch (IOException e) {
			System.err.println("[fuehrerschein] Konnte Lizenzen nicht speichern: " + e);
		}
	}

	boolean has(UUID player, String type) {
		Set<String> set = map.get(player);
		return set != null && set.contains(type);
	}

	void grant(UUID player, String type) {
		map.computeIfAbsent(player, k -> new HashSet<>()).add(type);
		save();
	}

	void clear(UUID player) {
		map.remove(player);
		save();
	}
}
