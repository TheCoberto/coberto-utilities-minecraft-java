package com.thecoberto.utilities.events;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays the saved history lines ("**Dec 25** · 🏁 Race Night: Parkour Race: 🥇 DrCrobus (18.8s)") out for
 * the Discord board, with short lines that don't wrap on a phone. Only the display: the saved lines
 * keep their format, since HourEvent.repairLegacySchedule reads them.
 */
final class HistoryBoard {
	private static final String WINNER = ": 🥇 ", STARS = " · stars: ";
	private static final List<String> NO_RESULT = List.of("nobody scored", "no faction scored");

	private HistoryBoard() {
	}

	/** The newest {@code max} entries (markdown), a blank line between them. */
	static String discord(List<String> history, int max) {
		if (history.isEmpty()) return "*No events yet.*";
		List<String> out = new ArrayList<>();
		for (String line : history.subList(0, Math.min(max, history.size()))) out.add(entry(line));
		return String.join("\n\n", out);
	}

	/** One entry; a line in an unknown format is shown as it was saved. */
	static String entry(String line) {
		int dateEnd = line.indexOf("** · ");
		if (!line.startsWith("**") || dateEnd < 0) return line;
		String date = line.substring(2, dateEnd), event = line.substring(dateEnd + 5);
		for (String none : NO_RESULT) {
			if (event.endsWith(": " + none)) {
				return "-# " + title(event.substring(0, event.length() - none.length() - 2)) + " · " + date + " · " + none;
			}
		}
		int winner = event.indexOf(WINNER);
		if (winner < 0) return line;
		String title = title(event.substring(0, winner)), result = event.substring(winner + WINNER.length());
		int stars = result.indexOf(STARS);
		String who = stars < 0 ? result : result.substring(0, stars);
		// The icon stays outside the bold: "⚔️ **Faction War** · Dec 26"
		int space = title.indexOf(' ');
		StringBuilder out = new StringBuilder(title.substring(0, space + 1)).append("**").append(title.substring(space + 1)).append("** · ").append(date)
				.append("\n🥇 ").append(WarStats.escape(who));
		if (stars >= 0) out.append("\n⭐ ").append(names(result.substring(stars + STARS.length())));
		return out.toString();
	}

	/** "🏁 Race Night: Parkour Race" -> "🏁 Parkour Race". */
	private static String title(String title) {
		return title.replace("Race Night: ", "");
	}

	/** "A, B, A" -> "A ×2, B". */
	private static String names(String list) {
		Map<String, Integer> count = new LinkedHashMap<>();
		for (String name : list.split(", ")) count.merge(name, 1, Integer::sum);
		List<String> out = new ArrayList<>();
		count.forEach((name, n) -> out.add(WarStats.escape(name) + (n > 1 ? " ×" + n : "")));
		return String.join(", ", out);
	}
}
