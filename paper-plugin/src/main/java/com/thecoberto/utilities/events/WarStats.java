package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Money;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The Faction War records, kept for good in faction-war-stats.yml (the war's own scores are wiped
 * when the next one is announced): wars won per faction, and every player's all-time totals (wars
 * played and won, kills, money earned, Control Point time, service, category stars, prize money).
 * Also the reward receipts still waiting for players who were offline when a war ended.
 * <p>
 * The file also holds {@code board}: the records as colored lines, for the board at The Oasis
 * (oasis.sk reads it). Players are kept as tab-separated lines, since Bedrock names start with a
 * dot, which a YAML path can't hold.
 */
final class WarStats {
	static final List<String> FACTIONS = List.of("azure", "verdant", "crimson");
	private static final String[] LEADER_LABELS = {"&c⚔ Kills", "&a💰 Earned", "&b🚩 Point time", "&d🛠 Service"};
	private static final String[] DISCORD_LABELS = {"⚔️ Kills", "💰 Earned", "🚩 Point time", "🛠️ Service"};

	static final class Totals {
		int wars, wins, stars;
		/** kills, money earned, Control Point seconds, service. */
		final double[] score = new double[4];
		double prize;
	}

	private final Map<String, Totals> players = new LinkedHashMap<>();
	private final Map<String, Integer> factionWins = new LinkedHashMap<>();
	/** Lower-case name -> receipts to show at their next login. */
	private final Map<String, List<String>> pending = new LinkedHashMap<>();
	private int wars;
	/** The last war: "Dec 5 · Crimson Dominion won", and who got what (a header per faction, then " • player: $total (bonus)"). */
	private String lastTitle = "";
	private List<String> lastResults = new ArrayList<>();

	// ---------- recording ----------

	void lastResults(String title, List<String> lines) {
		lastTitle = title;
		lastResults = new ArrayList<>(lines);
	}

	String lastTitle() {
		return lastTitle;
	}

	List<String> lastResults() {
		return lastResults;
	}

	/** A war ended with a winner. */
	void warWon(String faction) {
		wars++;
		factionWins.merge(faction, 1, Integer::sum);
	}

	/** One player's row from the war that just ended. counted: false for their second row in the same war. */
	void played(String name, double[] row, boolean won, boolean counted) {
		Totals t = players.computeIfAbsent(name, k -> new Totals());
		if (counted) t.wars++;
		if (won) t.wins++;
		for (int c = 0; c < 4 && c < row.length; c++) t.score[c] += row[c];
	}

	void paid(String name, double amount) {
		players.computeIfAbsent(name, k -> new Totals()).prize += amount;
	}

	/** Top player of a category in a war. */
	void star(String name) {
		players.computeIfAbsent(name, k -> new Totals()).stars++;
	}

	void owe(String name, String receipt) {
		pending.computeIfAbsent(name.toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(receipt);
	}

	/** The receipts waiting for this player (removed: they're being shown now). */
	List<String> takeReceipts(String name) {
		List<String> list = pending.remove(name.toLowerCase(Locale.ROOT));
		return list == null ? List.of() : list;
	}

	// ---------- reading ----------

	int wars() {
		return wars;
	}

	int wins(String faction) {
		return factionWins.getOrDefault(faction, 0);
	}

	Totals totals(String name) {
		for (Map.Entry<String, Totals> e : players.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
		return null;
	}

	/** Factions, most wars won first. */
	List<String> factionsByWins() {
		List<String> order = new ArrayList<>(FACTIONS);
		order.sort((a, b) -> Integer.compare(wins(b), wins(a)));
		return order;
	}

	/** Players with the most wars won (then stars, then prize money). */
	List<Map.Entry<String, Totals>> mostWins(int n) {
		List<Map.Entry<String, Totals>> list = new ArrayList<>(players.entrySet());
		list.removeIf(e -> e.getValue().wins <= 0);
		list.sort(Comparator.<Map.Entry<String, Totals>>comparingInt(e -> -e.getValue().wins)
				.thenComparingInt(e -> -e.getValue().stars)
				.thenComparingDouble(e -> -e.getValue().prize));
		return list.subList(0, Math.min(n, list.size()));
	}

	/** The all-time best players in a category (0 kills, 1 money, 2 Control Point time, 3 service). */
	List<Map.Entry<String, Totals>> leaders(int category, int n) {
		List<Map.Entry<String, Totals>> list = new ArrayList<>(players.entrySet());
		list.removeIf(e -> e.getValue().score[category] <= 0);
		list.sort(Comparator.comparingDouble(e -> -e.getValue().score[category]));
		return list.subList(0, Math.min(n, list.size()));
	}

	static String amount(int category, double v) {
		return switch (category) {
			case 1 -> Money.format(v);
			case 2 -> time(v);
			default -> String.valueOf(Math.round(v));
		};
	}

	/** Like FactionWar.minutes, but a short hold shows its seconds instead of "0m". */
	static String time(double seconds) {
		return seconds < 60 ? Math.round(seconds) + "s" : FactionWar.minutes(seconds);
	}

	private static String color(String faction) {
		return switch (faction) {
			case "azure" -> "&9Azure";
			case "verdant" -> "&aVerdant";
			case "crimson" -> "&cCrimson";
			default -> "&f" + faction;
		};
	}

	/** The records as colored lines (& codes): the Oasis board, and /event records. */
	List<String> boardLines(int top) {
		List<String> out = new ArrayList<>();
		if (wars == 0) {
			out.add("&7No war has finished yet.");
			return out;
		}
		StringBuilder won = new StringBuilder("&7Wars won: ");
		for (String f : factionsByWins()) won.append(won.length() > 12 ? " &8· " : "").append(color(f)).append(" &f").append(wins(f));
		out.add(won.toString());
		out.add("&e&lMost Wars Won");
		int i = 0;
		for (Map.Entry<String, Totals> e : mostWins(top)) {
			Totals t = e.getValue();
			out.add("&e" + (++i) + ". &f" + e.getKey() + " &7- &6" + t.wins + " &8of " + t.wars + (t.stars > 0 ? " &e" + t.stars + "★" : ""));
		}
		if (i == 0) out.add("&8Nobody yet");
		out.add("&e&lAll-Time Leaders");
		for (int c = 0; c < 4; c++) {
			List<Map.Entry<String, Totals>> best = leaders(c, 1);
			out.add(LEADER_LABELS[c] + ": " + (best.isEmpty() ? "&8nobody yet"
					: "&f" + best.get(0).getKey() + " &7(" + amount(c, best.get(0).getValue().score[c]) + ")"));
		}
		return out;
	}

	/** The top n of each category, for /event records. */
	List<String> leaderLines(int n) {
		List<String> out = new ArrayList<>();
		for (int c = 0; c < 4; c++) {
			StringBuilder line = new StringBuilder(LEADER_LABELS[c] + ": &f");
			List<Map.Entry<String, Totals>> best = leaders(c, n);
			if (best.isEmpty()) line.append("&8nobody yet");
			for (int i = 0; i < best.size(); i++) {
				line.append(i == 0 ? "" : "&7, &f").append(i + 1).append(". ").append(best.get(i).getKey())
						.append(" &7(").append(amount(c, best.get(i).getValue().score[c])).append(")");
			}
			out.add(line.toString());
		}
		return out;
	}

	/** One player's all-time line, or null if they never took part. */
	String mine(String name) {
		Totals t = totals(name);
		if (t == null) return null;
		return "&fYou: &6" + t.wins + " &fwon of &6" + t.wars + " &fwar" + (t.wars == 1 ? "" : "s") + " &8· &f" + Math.round(t.score[0]) + " kills &8· &f"
				+ Money.format(t.score[1]) + " earned &8· &f" + time(t.score[2]) + " on points &8· &f" + Math.round(t.score[3]) + " service &8· &e"
				+ t.stars + "★ &8· &a" + Money.format(t.prize) + " in prizes";
	}

	/** The records for the Discord Event History board (markdown). */
	String discord(Function<String, String> factionName, int top) {
		if (wars == 0) return "*No war has finished yet.*";
		StringBuilder out = new StringBuilder("**Wars won:** ");
		int i = 0;
		for (String f : factionsByWins()) out.append(i++ == 0 ? "" : " · ").append(factionName.apply(f)).append(" **").append(wins(f)).append("**");
		out.append("\n**Most wars won:** ");
		i = 0;
		for (Map.Entry<String, Totals> e : mostWins(top)) {
			out.append(i++ == 0 ? "" : " · ").append(i).append(". ").append(escape(e.getKey())).append(" (").append(e.getValue().wins).append(")");
		}
		if (i == 0) out.append("nobody yet");
		out.append("\n**All-time leaders:**");
		for (int c = 0; c < 4; c++) {
			out.append('\n').append(DISCORD_LABELS[c]).append(": ");
			List<Map.Entry<String, Totals>> best = leaders(c, 3);
			if (best.isEmpty()) out.append("nobody yet");
			for (int k = 0; k < best.size(); k++) {
				out.append(k == 0 ? "" : " · ").append(escape(best.get(k).getKey())).append(" (").append(amount(c, best.get(k).getValue().score[c])).append(")");
			}
		}
		return out.toString();
	}

	/** Discord markdown: an underscore in a name would start italics. */
	static String escape(String name) {
		return name.replace("_", "\\_").replace("*", "\\*");
	}

	// ---------- the file ----------

	void load(File file) {
		YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
		wars = y.getInt("wars");
		factionWins.clear();
		for (String line : y.getStringList("faction-wins")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) factionWins.put(p[1], Integer.parseInt(p[0]));
			} catch (NumberFormatException ignored) {
			}
		}
		players.clear();
		for (String line : y.getStringList("players")) {
			// wars, wins, stars, kills, money, hold seconds, service, prize money, name
			String[] p = line.split("\t", 9);
			if (p.length < 9) continue;
			try {
				Totals t = new Totals();
				t.wars = Integer.parseInt(p[0]);
				t.wins = Integer.parseInt(p[1]);
				t.stars = Integer.parseInt(p[2]);
				for (int c = 0; c < 4; c++) t.score[c] = Double.parseDouble(p[3 + c]);
				t.prize = Double.parseDouble(p[7]);
				players.put(p[8], t);
			} catch (NumberFormatException ignored) {
			}
		}
		lastTitle = y.getString("last-title", "");
		lastResults = new ArrayList<>(y.getStringList("last-results"));
		pending.clear();
		for (String line : y.getStringList("pending")) {
			String[] p = line.split("\t", 2);
			if (p.length == 2) owe(p[0], p[1]);
		}
	}

	void save(File file) throws IOException {
		YamlConfiguration y = new YamlConfiguration();
		y.set("wars", wars);
		List<String> wins = new ArrayList<>();
		factionWins.forEach((f, n) -> wins.add(n + "\t" + f));
		y.set("faction-wins", wins);
		List<String> list = new ArrayList<>();
		players.forEach((name, t) -> list.add(t.wars + "\t" + t.wins + "\t" + t.stars + "\t" + t.score[0] + "\t" + t.score[1] + "\t"
				+ t.score[2] + "\t" + t.score[3] + "\t" + t.prize + "\t" + name));
		y.set("players", list);
		List<String> owed = new ArrayList<>();
		pending.forEach((name, receipts) -> receipts.forEach(r -> owed.add(name + "\t" + r)));
		y.set("pending", owed);
		y.set("last-title", lastTitle);
		y.set("last-results", lastResults);
		y.set("board", boardLines(5));
		y.save(file);
	}
}
