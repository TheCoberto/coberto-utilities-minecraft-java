package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Money;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The week-long Faction Battle, running alongside the weekly events: from one Saturday event to the
 * next, the factions compete, alternating each week between
 * <ul>
 *   <li><b>kills</b>: a point for every kill of a player from another faction, and</li>
 *   <li><b>money</b>: every dollar members earn (balance going up while online: jobs, selling,
 *       shops, prizes...; spending doesn't count against you).</li>
 * </ul>
 * At the end, the faction with the most wins: every member who helped (scored at least once) gets
 * the reward, and the week's top player gets a bonus. Main thread only.
 */
final class FactionBattle {
	enum Mode { KILLS, MONEY }

	private final Function<Player, String> factionOf;
	Mode mode = Mode.KILLS;
	/**
	 * "name	faction" -> [faction, amount, name]. Keyed by both, so points stay with the faction they
	 * were earned for: switching mid-week doesn't carry them over, and only work done for the winning
	 * faction is rewarded.
	 */
	private final Map<String, Object[]> players = new LinkedHashMap<>();
	/** Last balance seen per online player, for counting money earned. */
	private final Map<UUID, Double> lastBalance = new HashMap<>();

	FactionBattle(Function<Player, String> factionOf) {
		this.factionOf = factionOf;
	}

	String title() {
		return mode == Mode.KILLS ? "⚔️ Faction Battle: Kills" : "💰 Faction Battle: Money";
	}

	String howToPlay() {
		return mode == Mode.KILLS
				? "All week, every kill of a player from another faction is a point for your faction (Fighters only)."
				: "All week, every dollar you earn counts for your faction: jobs, selling, shops, prizes.";
	}

	/** Starts a new week in the other mode. */
	void startNew() {
		mode = mode == Mode.KILLS ? Mode.MONEY : Mode.KILLS;
		players.clear();
		lastBalance.clear();
		for (Player p : Bukkit.getOnlinePlayers()) lastBalance.put(p.getUniqueId(), Money.get(p));
	}

	void kill(Player killer, Player victim) {
		if (mode != Mode.KILLS) return;
		String a = factionOf.apply(killer), b = factionOf.apply(victim);
		if (a.isEmpty() || b.isEmpty() || a.equals(b)) return;
		add(killer.getName(), a, 1);
	}

	/** Every 30 seconds: money earned since the last look counts (money mode). */
	void sample() {
		if (mode != Mode.MONEY) return;
		for (Player p : Bukkit.getOnlinePlayers()) {
			double now = Money.get(p);
			Double before = lastBalance.put(p.getUniqueId(), now);
			if (before == null || now <= before) continue;
			String f = factionOf.apply(p);
			if (!f.isEmpty()) add(p.getName(), f, now - before);
		}
	}

	/** A player just joined: start counting from their current balance (no credit for offline). */
	void joined(Player p) {
		lastBalance.put(p.getUniqueId(), Money.get(p));
	}

	/** Prize money from the weekly event shouldn't count: look again after paying it. */
	void resync() {
		for (Player p : Bukkit.getOnlinePlayers()) lastBalance.put(p.getUniqueId(), Money.get(p));
	}

	private void add(String name, String faction, double amount) {
		Object[] row = players.computeIfAbsent(name + "	" + faction, k -> new Object[] {faction, 0.0, name});
		row[1] = (double) row[1] + amount;
	}

	Map<String, Double> factionTotals() {
		Map<String, Double> totals = new LinkedHashMap<>();
		for (Object[] row : players.values()) totals.merge((String) row[0], (double) row[1], Double::sum);
		return totals;
	}

	String amount(double v) {
		return mode == Mode.KILLS ? Math.round(v) + (Math.round(v) == 1 ? " kill" : " kills") : Money.format(v);
	}

	/**
	 * Ends the week: pays every helper in the winning faction, plus the top player's bonus.
	 * Returns the results text (Discord markdown).
	 */
	String conclude(double reward, double bonus, Function<String, String> factionName) {
		Map<String, Double> totals = factionTotals();
		if (totals.isEmpty()) return "No faction scored this week.";
		List<Map.Entry<String, Double>> ranked = new ArrayList<>(totals.entrySet());
		ranked.sort(Map.Entry.<String, Double>comparingByValue().reversed());
		String winner = ranked.get(0).getKey();
		StringBuilder out = new StringBuilder();
		String[] medals = {"🥇", "🥈", "🥉"};
		for (int i = 0; i < ranked.size() && i < 3; i++) {
			out.append(medals[i]).append(" **").append(factionName.apply(ranked.get(i).getKey())).append("**: ")
					.append(amount(ranked.get(i).getValue())).append('\n');
		}
		int paid = 0;
		Map<String, Double> perPlayer = new HashMap<>();
		for (Object[] row : players.values()) perPlayer.merge((String) row[2], (double) row[1], Double::sum);
		String top = null;
		double topAmount = -1;
		for (Map.Entry<String, Double> e : perPlayer.entrySet()) {
			if (e.getValue() > topAmount) {
				topAmount = e.getValue();
				top = e.getKey();
			}
		}
		for (Object[] row : players.values()) {
			double amount = (double) row[1];
			if (!winner.equals(row[0]) || amount <= 0) continue;
			OfflinePlayer p = Bukkit.getOfflinePlayerIfCached((String) row[2]);
			if (p != null) {
				Money.give(p, reward);
				paid++;
			}
		}
		out.append('\n').append(factionName.apply(winner)).append(" wins! ").append(paid).append(paid == 1 ? " member who helped" : " members who helped")
				.append(" got **").append(Money.format(reward)).append("** each.");
		if (top != null && bonus > 0) {
			OfflinePlayer p = Bukkit.getOfflinePlayerIfCached(top);
			if (p != null) Money.give(p, bonus);
			out.append("\n⭐ Top player: **").append(top).append("** (").append(amount(topAmount)).append(") got a **")
					.append(Money.format(bonus)).append("** bonus.");
		}
		return out.toString();
	}

	// ---------- saving ----------

	void save(ConfigurationSection to) {
		to.set("mode", mode.name());
		// A list: Bedrock names start with "." which YAML paths can't hold.
		List<String> list = new ArrayList<>();
		players.values().forEach(row -> list.add(row[1] + "\t" + row[0] + "\t" + row[2]));
		to.set("players", list);
	}

	void load(ConfigurationSection from) {
		if (from == null) return;
		try {
			mode = Mode.valueOf(from.getString("mode", "KILLS"));
		} catch (IllegalArgumentException ignored) {
		}
		players.clear();
		for (String line : from.getStringList("players")) {
			String[] p = line.split("\t", 3);
			try {
				if (p.length == 3) players.put(p[2] + "	" + p[1], new Object[] {p[1], Double.parseDouble(p[0]), p[2]});
			} catch (NumberFormatException ignored) {
			}
		}
	}
}
