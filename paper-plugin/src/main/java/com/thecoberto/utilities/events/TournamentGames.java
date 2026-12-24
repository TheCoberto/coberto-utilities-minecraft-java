package com.thecoberto.utilities.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** How each minigame is scored in the Minigame Tournament, and which ones may be picked. */
final class TournamentGames {
	/** WINS needs opponents; SCORE is the best score and TIME the fastest finish, both possible alone. */
	enum Mode { WINS, SCORE, TIME }

	/** A game with a score you can earn alone: its unit, and the least that counts by default. */
	record Scored(String one, String many, double least) {
		String format(double v) {
			long n = Math.round(v);
			return one.equals("wave") ? "wave " + n : n + " " + (n == 1 ? one : many);
		}
	}

	private static final Map<String, Scored> SCORED = Map.of(
			"thimble", new Scored("point", "points", 5),
			"archery", new Scored("point", "points", 50),
			"snake", new Scored("apple", "apples", 5),
			"block party", new Scored("round", "rounds", 3),
			"tnt run", new Scored("second", "seconds", 20),
			"mob arena", new Scored("wave", "waves", 3));

	private TournamentGames() {}

	private static String key(String game) {
		return game.trim().toLowerCase(Locale.ROOT).replaceFirst("^the ", "");
	}

	static boolean same(String first, String second) {
		return key(first).equals(key(second));
	}

	/** Null for games that can't be scored alone. */
	static Scored scored(String game) {
		return SCORED.get(key(game));
	}

	static Mode mode(String game, List<String> races) {
		if (races.stream().anyMatch(race -> same(race, game))) return Mode.TIME;
		return scored(game) != null ? Mode.SCORE : Mode.WINS;
	}

	/**
	 * The games that may be picked: no repeats of the previous one, and games that need opponents
	 * only when versus is true (or when there is nothing else).
	 */
	static List<String> choices(List<String> games, List<String> races, String previous, boolean versus) {
		List<String> all = new ArrayList<>();
		for (String candidate : games) {
			String name = candidate.trim();
			if (!name.isEmpty() && !same(name, previous) && all.stream().noneMatch(existing -> same(existing, name))) all.add(name);
		}
		if (versus) return all;
		List<String> alone = all.stream().filter(name -> mode(name, races) != Mode.WINS).toList();
		return alone.isEmpty() ? all : alone;
	}
}
