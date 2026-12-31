package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Money;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The weekly Faction War. A cycle every week:
 * <ol>
 *   <li><b>Prep</b> (2 days by default): announced on Discord and in game; players can still switch
 *       factions.</li>
 *   <li><b>Battle</b> (the other 5 days): faction switching is locked, the three Control Points are
 *       live the whole time, and three things count for each faction: <b>kills</b> of players from
 *       other factions, <b>money earned</b> (balance going up while online, except gambling and prizes), and <b>Control Point
 *       time</b> (every second a faction holds a point, Fighters only to capture).</li>
 *   <li><b>Results</b>: each category ranks the factions (3/2/1 points); the most points wins.
 *       Every member who helped is paid by their faction's place, the top player in each
 *       category gets a bonus, and it goes in the Event History. Then the next war's prep starts.</li>
 * </ol>
 * Points stay with the faction they were earned for. Main thread only.
 */
final class FactionWar {
	enum Phase { PREP, BATTLE }

	private static final String[] CATEGORIES = {"kills", "money", "hold", "service"};
	private static final String[] CATEGORY_NAMES = {"⚔️ Kills", "💰 Money earned", "🚩 Control Point time", "🛠️ Service"};

	private final Host host;
	private final List<ControlPoint> points;
	private final Function<Player, String> factionOf;
	private final Function<String, String> factionName;

	private Phase phase;
	private long battleStart, battleEnd;
	/** The last battle day whose standings went to Discord (1 = a day in). */
	private int postedDay;
	/** The last countdown second shown before the battle (so each number shows once). */
	private long lastCount;
	/** Hostile mobs counted per player today (for the daily Service cap). Not saved: a restart resets it. */
	private final Map<java.util.UUID, Integer> mobKills = new HashMap<>();
	private String mobDay = "";
	/** Balance just before a death, so the baseline can reset after the death tax is applied. */
	private final Map<java.util.UUID, Double> preDeath = new HashMap<>();
	/** "name\tfaction" -> [kills, money, hold seconds]. */
	private final Map<String, double[]> rows = new LinkedHashMap<>();
	/** Faction -> seconds of points held (a point counts even with nobody standing on it). */
	private final Map<String, Double> factionHold = new HashMap<>();
	private final Map<UUID, Double> lastBalance = new HashMap<>();
	private final Set<UUID> excludedBalanceChanges = new HashSet<>();
	private int ticks;

	FactionWar(Host host, List<ControlPoint> points, Function<Player, String> factionOf, Function<String, String> factionName) {
		this.host = host;
		this.points = points;
		this.factionOf = factionOf;
		this.factionName = factionName;
	}

	boolean enabled() {
		return host.settings("faction-war").getBoolean("enabled", true);
	}

	boolean battling() {
		return phase == Phase.BATTLE;
	}

	private Weekly results() {
		return Weekly.of(host.settings("faction-war"), "SATURDAY", "20:00", host.zone());
	}

	private long battleSeconds() {
		int prep = Math.max(0, Math.min(6, host.settings("faction-war").getInt("prep-days", 2)));
		return (7 - prep) * 24 * 3600L;
	}

	// ---------- the clock ----------

	/** Every 30 seconds. */
	void tick(long now) {
		if (phase == Phase.BATTLE) sampleMoney();
		if (!enabled()) return;
		if (phase == null || now >= battleEnd + 3600) {
			if (phase == Phase.BATTLE) endBattle();
			announce(now);
			return;
		}
		if (phase == Phase.PREP && now >= battleStart) startBattle();
		else if (phase == Phase.BATTLE && now >= battleEnd) {
			endBattle();
			announce(now);
		} else if (phase == Phase.BATTLE) dailyUpdate(now);
	}

	/** Once a day during the battle (at the hour it started): the standings so far, to Discord. */
	private void dailyUpdate(long now) {
		int day = (int) ((now - battleStart) / 86400);
		if (day < 1 || day <= postedDay) return;
		postedDay = day;
		host.save();
		Map<String, double[]> totals = factionTotals();
		StringBuilder out = new StringBuilder();
		if (totals.isEmpty()) {
			out.append("No faction has scored yet. Plenty of time left!\n");
		} else {
			Map<String, Integer> standing = placementPoints(totals);
			List<String> ranked = ranked(totals, standing);
			String[] medals = {"🥇", "🥈", "🥉"};
			for (int i = 0; i < ranked.size() && i < 3; i++) {
				String f = ranked.get(i);
				double[] t = totals.get(f);
				out.append(medals[i]).append(" **").append(factionName.apply(f)).append("** · ").append(standing.get(f)).append(" pts")
						.append(" (").append(Math.round(t[0])).append(" kills, ").append(Money.format(t[1])).append(" earned, ")
						.append(minutes(t[2])).append(" held, ").append(Math.round(t[3])).append(" service)\n");
			}
			out.append('\n');
			for (int c = 0; c < CATEGORY_NAMES.length; c++) {
				Map<String, Double> perPlayer = new HashMap<>();
				for (Map.Entry<String, double[]> e : rows.entrySet()) perPlayer.merge(e.getKey().split("\t", 2)[0], e.getValue()[c], Double::sum);
				String top = null;
				double best = 0;
				for (Map.Entry<String, Double> e : perPlayer.entrySet()) {
					if (e.getValue() > best) {
						best = e.getValue();
						top = e.getKey();
					}
				}
				if (top == null) continue;
				String amount = c == 0 ? Math.round(best) + " kills" : c == 1 ? Money.format(best) : c == 2 ? minutes(best) : Math.round(best) + " service";
				out.append("⭐ ").append(CATEGORY_NAMES[c]).append(" leader: **").append(top).append("** (").append(amount).append(")\n");
			}
		}
		StringBuilder cps = new StringBuilder();
		for (ControlPoint cp : points) cps.append(cps.isEmpty() ? "" : " · ").append(cp.label()).append(": ")
				.append(cp.owner().isEmpty() ? "neutral" : factionName.apply(cp.owner()));
		if (!cps.isEmpty()) out.append("\n🚩 ").append(cps).append('\n');
		out.append("\nThe battle ends **").append(Weekly.when(battleEnd, host.zone())).append("**.");
		host.update("📊 Faction War: day " + day + " standings", out.toString(), 0xE67E22, false);
		host.broadcast(Component.text("Faction War, day " + day + " standings:", NamedTextColor.GOLD));
		for (String line : out.toString().split("\n")) {
			if (!line.isBlank()) Bukkit.broadcast(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
		}
		host.fanfare("⚔ Faction War: Day " + day, NamedTextColor.RED, "Standings are in chat · /event", "event.raid.horn");
	}

	/** Placement points per category: 3 for the best, 2, 1 (only for a faction that scored in it). */
	private static Map<String, Integer> placementPoints(Map<String, double[]> totals) {
		Map<String, Integer> standing = new LinkedHashMap<>();
		for (String f : totals.keySet()) standing.put(f, 0);
		for (int c = 0; c < CATEGORY_NAMES.length; c++) {
			final int cat = c;
			List<String> order = new ArrayList<>(totals.keySet());
			order.sort((a, b) -> Double.compare(totals.get(b)[cat], totals.get(a)[cat]));
			for (int i = 0; i < order.size() && i < 3; i++) {
				if (totals.get(order.get(i))[cat] > 0) standing.merge(order.get(i), 3 - i, Integer::sum);
			}
		}
		return standing;
	}

	/** Factions best first: placement points, then overall effort. */
	private static List<String> ranked(Map<String, double[]> totals, Map<String, Integer> standing) {
		List<String> ranked = new ArrayList<>(standing.keySet());
		ranked.sort((a, b) -> {
			int byPoints = Integer.compare(standing.get(b), standing.get(a));
			if (byPoints != 0) return byPoints;
			double sa = totals.get(a)[0] + totals.get(a)[2] / 60 + totals.get(a)[1] / 1000 + totals.get(a)[3] / 10;
			double sb = totals.get(b)[0] + totals.get(b)[2] / 60 + totals.get(b)[1] / 1000 + totals.get(b)[3] / 10;
			return Double.compare(sb, sa);
		});
		return ranked;
	}

	/** Announces the next war: prep now, battle from battleStart to battleEnd. */
	void announce(long now) {
		battleEnd = results().next(now);
		battleStart = battleEnd - battleSeconds();
		if (now >= battleStart) {
			// Too late for a full battle this week: next week's.
			battleEnd += 7 * 24 * 3600L;
			battleStart += 7 * 24 * 3600L;
		}
		phase = Phase.PREP;
		rows.clear();
		factionHold.clear();
		host.save();
		host.update("📣 Faction War is coming!",
				"**Prep:** now until " + Weekly.when(battleStart, host.zone()) + ". Gear up, and switch factions now if you want: it locks when the battle starts.\n"
						+ "**Battle:** " + Weekly.when(battleStart, host.zone()) + " to " + Weekly.when(battleEnd, host.zone()) + ".\n\n"
						+ howItWorks() + "\n\n🏆 " + prizeText(), 0xE74C3C, true);
		host.broadcast(Component.text("Faction War is coming! Battle starts " + Weekly.when(battleStart, host.zone())
				+ ". Switch factions before then if you want. /event", NamedTextColor.YELLOW));
		host.fanfare("⚔ Faction War is coming!", NamedTextColor.RED, "Battle starts " + Weekly.when(battleStart, host.zone()), "event.raid.horn");
	}

	/** Staff: start the battle now (ends at the usual results time, at least an hour away). */
	void startNow() {
		long now = Instant.now().getEpochSecond();
		if (phase == null) {
			battleEnd = results().next(now);
		}
		battleStart = now;
		if (battleEnd < now + 3600) battleEnd = now + 3600;
		startBattle();
	}

	private void startBattle() {
		phase = Phase.BATTLE;
		postedDay = 0;
		rows.clear();
		factionHold.clear();
		lastBalance.clear();
		for (Player p : Bukkit.getOnlinePlayers()) lastBalance.put(p.getUniqueId(), Money.get(p));
		points.forEach(ControlPoint::reset);
		host.lockFactions(true);
		host.save();
		host.update("⚔️ The Faction War has begun!", howItWorks() + "\n\nIt ends **" + Weekly.when(battleEnd, host.zone())
				+ "**. Faction switching is locked until then.", 0xC0392B, true);
		host.broadcast(Component.text("The Faction War has begun! ", NamedTextColor.RED)
				.append(Component.text("Kills, money earned and Control Points all count until " + Weekly.when(battleEnd, host.zone())
						+ ". Faction switching is locked. /event", NamedTextColor.WHITE)));
		host.fanfare("⚔ FACTION WAR", NamedTextColor.DARK_RED, "The battle has begun!", "event.raid.horn");
	}

	/** Ends the battle: standings, rewards, history. */
	void endBattle() {
		phase = Phase.PREP;
		host.lockFactions(false);
		points.forEach(ControlPoint::reset);
		Map<String, double[]> totals = factionTotals();
		if (totals.isEmpty()) {
			host.update("🏁 Faction War: results", "No faction scored this time.", 0xF1C40F, false);
			host.fanfare("⚔ The Faction War is over", NamedTextColor.GOLD, "No faction scored this time", "event.raid.horn");
			host.history("⚔️ Faction War: no faction scored");
			host.save();
			return;
		}
		// Placement points per category: 3 for the best, 2, 1.
		Map<String, Integer> standing = new LinkedHashMap<>();
		for (String f : totals.keySet()) standing.put(f, 0);
		for (int c = 0; c < CATEGORY_NAMES.length; c++) {
			final int cat = c;
			List<String> order = new ArrayList<>(totals.keySet());
			order.sort((a, b) -> Double.compare(totals.get(b)[cat], totals.get(a)[cat]));
			for (int i = 0; i < order.size() && i < 3; i++) {
				if (totals.get(order.get(i))[cat] > 0) standing.merge(order.get(i), 3 - i, Integer::sum);
			}
		}
		List<String> ranked = new ArrayList<>(standing.keySet());
		ranked.sort((a, b) -> {
			int byPoints = Integer.compare(standing.get(b), standing.get(a));
			if (byPoints != 0) return byPoints;
			double sa = totals.get(a)[0] + totals.get(a)[2] / 60 + totals.get(a)[1] / 1000 + totals.get(a)[3] / 10;
			double sb = totals.get(b)[0] + totals.get(b)[2] / 60 + totals.get(b)[1] / 1000 + totals.get(b)[3] / 10;
			return Double.compare(sb, sa); // tie-break: overall effort
		});

		StringBuilder out = new StringBuilder();
		String[] medals = {"🥇", "🥈", "🥉"};
		List<?> prizes = host.settings("faction-war").getList("place-prizes", List.of(2000, 1000, 500));
		for (int i = 0; i < ranked.size() && i < 3; i++) {
			String f = ranked.get(i);
			double[] t = totals.get(f);
			out.append(medals[i]).append(" **").append(factionName.apply(f)).append("** · ").append(standing.get(f)).append(" pts")
					.append(" (").append(Math.round(t[0])).append(" kills, ").append(Money.format(t[1])).append(" earned, ")
					.append(minutes(t[2])).append(" held, ").append(Math.round(t[3])).append(" service)\n");
		}
		// Every helper paid by their faction's place (once per player, for the faction they helped).
		// Each one's rewards are also kept as lines for their own receipt (sent below), and the war
		// goes into the all-time records.
		WarStats stats = host.records();
		Map<String, List<String>> receipts = new LinkedHashMap<>();
		Map<String, Double> received = new HashMap<>();
		String[] places = {"1st", "2nd", "3rd"};
		int paid = 0;
		for (Map.Entry<String, double[]> e : rows.entrySet()) {
			String[] key = e.getKey().split("\t", 2);
			double[] r = e.getValue();
			if (r[0] + r[1] + r[2] + r[3] <= 0) continue;
			int place = ranked.indexOf(key[1]);
			stats.played(key[0], r, place == 0, !receipts.containsKey(key[0]));
			List<String> mine = receipts.computeIfAbsent(key[0], k -> new ArrayList<>());
			if (place == 0) {
				host.champion(key[0], "Faction War " + factionName.apply(key[1])); // everyone who helped the winning faction
				mine.add("Winner's Club access until the next war's winners take over (/winnersclub)");
			}
			if (place < 0 || place >= prizes.size() || !(prizes.get(place) instanceof Number n)) continue;
			OfflinePlayer p = Bukkit.getOfflinePlayerIfCached(key[0]);
			if (p != null && n.doubleValue() > 0) {
				Money.give(p, n.doubleValue());
				paid++;
				stats.paid(key[0], n.doubleValue());
				received.merge(key[0], n.doubleValue(), Double::sum);
				mine.add(Money.format(n.doubleValue()) + " for helping " + factionName.apply(key[1]) + " finish "
						+ (place < places.length ? places[place] : "#" + (place + 1)));
			}
		}
		out.append("\n💵 ").append(paid).append(paid == 1 ? " player who helped was" : " players who helped were")
				.append(" paid by their faction's place (").append(prizeAmounts()).append(").\n");
		// Category bonuses.
		double bonus = host.settings("faction-war").getDouble("category-bonus", 1500);
		List<String> tops = new ArrayList<>();
		Map<String, List<String>> starNotes = new HashMap<>();
		for (int c = 0; c < CATEGORY_NAMES.length; c++) {
			Map<String, Double> perPlayer = new HashMap<>();
			for (Map.Entry<String, double[]> e : rows.entrySet()) perPlayer.merge(e.getKey().split("\t", 2)[0], e.getValue()[c], Double::sum);
			String top = null;
			double best = 0;
			for (Map.Entry<String, Double> e : perPlayer.entrySet()) {
				if (e.getValue() > best) {
					best = e.getValue();
					top = e.getKey();
				}
			}
			if (top == null) continue;
			OfflinePlayer p = Bukkit.getOfflinePlayerIfCached(top);
			stats.star(top);
			if (p != null && bonus > 0) {
				starNotes.computeIfAbsent(top, k -> new ArrayList<>()).add("top " + CATEGORY_NAMES[c].replaceAll("[^\\p{L}\\p{N} ]", "").trim());
				Money.give(p, bonus);
				stats.paid(top, bonus);
				received.merge(top, bonus, Double::sum);
				receipts.computeIfAbsent(top, k -> new ArrayList<>()).add(Money.format(bonus) + " bonus for being the top player in "
						+ CATEGORY_NAMES[c].replaceAll("[^\\p{L}\\p{N} ]", "").trim());
			}
			String amount = c == 0 ? Math.round(best) + " kills" : c == 1 ? Money.format(best) : c == 2 ? minutes(best) : Math.round(best) + " service";
			out.append("⭐ ").append(CATEGORY_NAMES[c]).append(": **").append(top).append("** (").append(amount).append(")")
					.append(bonus > 0 ? " · +" + Money.format(bonus) : "").append('\n');
			tops.add(top);
		}
		String winner = ranked.get(0);
		stats.warWon(winner);
		host.update("🏁 Faction War: " + factionName.apply(winner) + " wins!", out.toString(), 0xF1C40F, false);
		host.broadcast(Component.text("The Faction War is over! " + factionName.apply(winner) + " wins!", NamedTextColor.GOLD));
		host.fanfare(factionName.apply(winner) + " wins!", NamedTextColor.GOLD, "The Faction War is over", "event.raid.horn");
		for (String line : out.toString().split("\n")) {
			if (!line.isBlank()) Bukkit.broadcast(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
		}
		// Each player's own receipt: right now if they're online, or the next time they log in.
		receipts.forEach((name, lines) -> {
			if (lines.isEmpty()) return;
			double total = received.getOrDefault(name, 0.0);
			String receipt = "Your Faction War rewards (" + factionName.apply(winner) + " won): " + String.join("; ", lines)
					+ (total > 0 ? ". " + Money.format(total) + " was added to your balance." : ".");
			Player online = host.onlinePlayer(name);
			if (online != null) sendReceipt(online, receipt);
			else stats.owe(name, receipt);
		});
		// Who got what, by faction: kept as the last war's results (/event results) and posted to Discord.
		List<String> results = new ArrayList<>();
		StringBuilder who = new StringBuilder();
		for (int i = 0; i < ranked.size() && i < 3; i++) {
			String f = ranked.get(i);
			double prize = i < prizes.size() && prizes.get(i) instanceof Number n ? n.doubleValue() : 0;
			String head = medals[i] + " " + factionName.apply(f) + " · " + Money.format(prize) + " each" + (i == 0 ? " + Winner's Club" : "");
			results.add(head);
			who.append(i == 0 ? "" : "\n").append("**").append(head).append("**\n");
			for (Map.Entry<String, double[]> e : rows.entrySet()) {
				String[] key = e.getKey().split("\t", 2);
				double[] r = e.getValue();
				if (!key[1].equals(f) || r[0] + r[1] + r[2] + r[3] <= 0) continue;
				List<String> notes = starNotes.getOrDefault(key[0], List.of());
				String line = key[0] + ": " + Money.format(received.getOrDefault(key[0], 0.0))
						+ (notes.isEmpty() ? "" : " (+" + Money.format(bonus * notes.size()) + " " + String.join(", ", notes) + ")");
				results.add(" • " + line);
				who.append("• ").append(WarStats.escape(line)).append('\n');
			}
		}
		String day = java.time.ZonedDateTime.now(host.zone()).format(java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US));
		stats.lastResults(day + " · " + factionName.apply(winner) + " won", results);
		host.update("💵 Faction War: who got what", who.toString(), 0x2ECC71, false);
		host.saveRecords();
		host.history("⚔️ Faction War: 🥇 " + factionName.apply(winner) + (tops.isEmpty() ? "" : " · stars: " + String.join(", ", tops)));
		host.save();
	}

	/** A player's own reward receipt, in chat with a sound (the results broadcast doesn't say who was paid what). */
	static void sendReceipt(Player p, String receipt) {
		p.sendMessage(Component.text("[Weekly Event] ", NamedTextColor.GOLD).append(Component.text(receipt, NamedTextColor.GREEN)));
		p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
	}


	// ---------- scoring ----------

	/** Every second during the battle: the Control Points. */
	void pointTick() {
		// Countdown to the battle (this runs every second; tick() only every 30), then start it on the dot.
		if (phase == Phase.PREP && enabled()) {
			long left = battleStart - java.time.Instant.now().getEpochSecond();
			if (left <= 0) {
				startBattle();
				return;
			}
			if (left != lastCount && (left == 60 || left <= 10)) {
				lastCount = left;
				if (left == 60 || left == 10) host.broadcast(Component.text("The Faction War begins in " + left + " seconds!", NamedTextColor.RED));
				if (left <= 10) host.fanfare(String.valueOf(left), NamedTextColor.RED, "The Faction War begins...", "block.note_block.pling");
			}
			return;
		}
		if (phase != Phase.BATTLE) return;
		for (ControlPoint cp : points) {
			String owner = cp.tick();
			if (owner.isEmpty()) continue;
			factionHold.merge(owner, 1.0, Double::sum);
			// A player's hold time: the Fighters who captured the point earn every second their faction
			// holds it, and so does a teammate for the seconds they stand in its ring (once each).
			Set<String> credited = new HashSet<>(cp.capturers());
			credited.addAll(cp.inRing.getOrDefault(owner, List.of()));
			for (String name : credited) row(name, owner)[2] += 1;
		}
		if (++ticks % 30 == 0) host.save();
	}

	void kill(Player killer, Player victim) {
		if (phase != Phase.BATTLE) return;
		String a = factionOf.apply(killer), b = factionOf.apply(victim);
		if (a.isEmpty() || b.isEmpty() || a.equals(b)) return;
		row(killer.getName(), a)[0] += 1;
		killer.sendActionBar(Component.text("+1 kill for " + factionName.apply(a) + " in the Faction War", NamedTextColor.GREEN));
	}

	/** Service points (anyone, Peaceful too): a Daily Bounty done (from Skript) or a hostile mob killed. */
	void service(Player p, double points, String why) {
		if (phase != Phase.BATTLE || points <= 0) return;
		String f = factionOf.apply(p);
		if (f.isEmpty()) return;
		row(p.getName(), f)[3] += points;
		p.sendActionBar(Component.text("+" + Math.round(points) + " service for " + factionName.apply(f) + " (" + why + ")", NamedTextColor.AQUA));
	}

	/** A hostile mob killed: 1 service point, at most mob-service-cap (100) a day per player; spawner mobs don't count. */
	void mobKill(Player killer) {
		if (phase != Phase.BATTLE) return;
		String day = java.time.LocalDate.now(host.zone()).toString();
		if (!day.equals(mobDay)) {
			mobDay = day;
			mobKills.clear();
		}
		int cap = host.settings("faction-war").getInt("mob-service-cap", 100);
		int n = mobKills.merge(killer.getUniqueId(), 1, Integer::sum);
		if (n > cap) return;
		service(killer, 1, n == cap ? "daily mob limit reached" : "mob");
	}

	private void sampleMoney() {
		for (Player p : Bukkit.getOnlinePlayers()) {
			UUID id = p.getUniqueId();
			boolean excluded = excludedBalanceChanges.remove(id);
			double now = Money.get(p);
			Double before = lastBalance.put(id, now);
			if (before == null) continue;
			double gain = countableBalanceIncrease(before, now, excluded);
			if (gain <= 0.005) continue;
			// Big jumps are logged with both readings to make unexpected balance changes traceable.
			if (gain >= 50) host.plugin().getLogger().info(String.format("Faction War: %s +%s money earned (balance %s -> %s, dead=%s)",
					p.getName(), Money.format(gain), Money.format(before), Money.format(now), p.isDead()));
			String f = factionOf.apply(p);
			if (!f.isEmpty()) row(p.getName(), f)[1] += gain;
		}
	}

	static double positiveBalanceIncrease(double before, double now) {
		return now > before ? now - before : 0;
	}

	static double countableBalanceIncrease(double before, double now, boolean excluded) {
		return excluded ? 0 : positiveBalanceIncrease(before, now);
	}

	/** One player's contribution this war, one line per faction they helped (usually one). */
	List<String> contribution(String player) {
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, double[]> e : rows.entrySet()) {
			String[] k = e.getKey().split("\t", 2);
			if (!k[0].equalsIgnoreCase(player)) continue;
			double[] r = e.getValue();
			out.add(factionName.apply(k[1]) + ": " + Math.round(r[0]) + " kills, " + Money.format(r[1]) + " earned, "
					+ minutes(r[2]) + " held, " + Math.round(r[3]) + " service");
		}
		return out;
	}

	/** The top n players in each category this war (all factions), formatted for chat. */
	List<String> topPlayers(int n) {
		List<String> out = new ArrayList<>();
		for (int c = 0; c < CATEGORY_NAMES.length; c++) {
			final int cat = c;
			Map<String, Double> per = new HashMap<>();
			for (Map.Entry<String, double[]> e : rows.entrySet()) per.merge(e.getKey().split("\t", 2)[0], e.getValue()[cat], Double::sum);
			List<Map.Entry<String, Double>> list = new ArrayList<>(per.entrySet());
			list.removeIf(e -> e.getValue() <= 0);
			list.sort(Map.Entry.<String, Double>comparingByValue().reversed());
			StringBuilder line = new StringBuilder(CATEGORY_NAMES[c].replaceAll("[^\\p{L}\\p{N} ]", "").trim() + ": ");
			if (list.isEmpty()) line.append("nobody yet");
			for (int i = 0; i < list.size() && i < n; i++) {
				double v = list.get(i).getValue();
				String amount = cat == 0 ? String.valueOf(Math.round(v)) : cat == 1 ? Money.format(v) : cat == 2 ? minutes(v) : String.valueOf(Math.round(v));
				line.append(i == 0 ? "" : ", ").append(i + 1).append(". ").append(list.get(i).getKey()).append(" (").append(amount).append(")");
			}
			out.add(line.toString());
		}
		return out;
	}

	List<ControlPoint> points() {
		return points;
	}

	String faction(String id) {
		return factionName.apply(id);
	}

	boolean battle() {
		return phase == Phase.BATTLE;
	}

	/** Before a death (lowest priority, before the death tax): remember the balance. */
	void beforeDeath(Player p) {
		if (phase == Phase.BATTLE) preDeath.put(p.getUniqueId(), Money.get(p));
	}

	/** After a death (a tick later, after the death tax): reset the sampler to the taxed balance. */
	void afterDeath(Player p) {
		Double pre = preDeath.remove(p.getUniqueId());
		if (pre == null || !p.isOnline()) return;
		double post = Money.get(p);
		lastBalance.put(p.getUniqueId(), post);
		excludedBalanceChanges.remove(p.getUniqueId());
		if (pre - post > 0.005) {
			host.plugin().getLogger().info(String.format("Faction War: %s lost %s at a death; the decrease is not counted as money earned.",
					p.getName(), Money.format(pre - post)));
		}
	}

	/**
	 * Staff correction: add delta to one category of a player's row for a faction (the faction they
	 * helped). category: kills, money, service. Returns the new value, or null if there's no such row.
	 */
	Double adjust(String player, String faction, String category, double delta) {
		int c = switch (category.toLowerCase(java.util.Locale.ROOT)) {
			case "kills" -> 0;
			case "money" -> 1;
			case "service" -> 3;
			default -> -1;
		};
		if (c < 0) return null;
		double[] r = null;
		for (Map.Entry<String, double[]> e : rows.entrySet()) {
			String[] k = e.getKey().split("\t", 2);
			if (k[0].equalsIgnoreCase(player) && k[1].equalsIgnoreCase(faction)) r = e.getValue();
		}
		if (r == null) return null;
		r[c] = Math.max(0, r[c] + delta);
		host.save();
		return r[c];
	}

	/** A player joined: count money from their current balance (none for offline earnings). */
	void joined(Player p) {
		resync(p);
	}

	/**
	 * A casino payout (slots, Blackjack) isn't earned: raise the baseline by it, so the next sample
	 * still counts anything else earned since the last one.
	 */
	void gamblingPayout(Player p, double paid) {
		if (paid > 0) lastBalance.computeIfPresent(p.getUniqueId(), (id, before) -> baselineAfterPayout(before, paid));
	}

	static double baselineAfterPayout(double before, double paid) {
		return before + paid;
	}

	/** Ignore the next sampled increase caused by an unearned balance change. */
	void excludeBalanceChange(Player p) {
		excludedBalanceChanges.add(p.getUniqueId());
	}

	void clearBalanceExclusion(Player p) {
		excludedBalanceChanges.remove(p.getUniqueId());
	}

	/** Reset one player's sampler baseline after a non-earning payment or grant. */
	void resync(Player p) {
		clearBalanceExclusion(p);
		lastBalance.put(p.getUniqueId(), Money.get(p));
	}

	/** Prize money paid by other events isn't "earned": look again after paying it. */
	void resync() {
		for (Player p : Bukkit.getOnlinePlayers()) resync(p);
	}

	private double[] row(String name, String faction) {
		return rows.computeIfAbsent(name + "\t" + faction, k -> new double[4]);
	}

	/** Faction -> [kills, money, hold seconds]. */
	Map<String, double[]> factionTotals() {
		Map<String, double[]> totals = new LinkedHashMap<>();
		for (Map.Entry<String, double[]> e : rows.entrySet()) {
			double[] t = totals.computeIfAbsent(e.getKey().split("\t", 2)[1], k -> new double[4]);
			t[0] += e.getValue()[0];
			t[1] += e.getValue()[1];
			t[3] += e.getValue()[3];
		}
		factionHold.forEach((f, s) -> totals.computeIfAbsent(f, k -> new double[4])[2] = s);
		return totals;
	}

	// ---------- text ----------

	String howItWorks() {
		StringBuilder pts = new StringBuilder();
		for (ControlPoint cp : points) pts.append(pts.isEmpty() ? "" : ", ").append(cp.label());
		return "Four things count for your faction:\n"
				+ "⚔️ **Kills** of players from other factions\n"
				+ "💰 **Money earned** (jobs, selling, shops; not gambling or Parkour prizes)\n"
				+ "🚩 **Control Point time**: every second your faction holds a point (" + pts + "). Fighters capture a point by outnumbering the others in its ring, and whoever captures it earns its time for as long as it's held.\n"
				+ "🛠️ **Service**: 10 per Daily Bounty done at The Oasis, 1 per hostile mob killed (up to 100 a day; not from spawners). Peaceful players can help here too!\n"
				+ "Each one ranks the factions (3, 2, 1 points). Most points wins.";
	}

	private String prizeAmounts() {
		List<?> prizes = host.settings("faction-war").getList("place-prizes", List.of(2000, 1000, 500));
		List<String> parts = new ArrayList<>();
		for (Object o : prizes) if (o instanceof Number n) parts.add(Money.format(n.doubleValue()));
		return String.join(" / ", parts);
	}

	String prizeText() {
		return "Everyone who helps is paid by their faction's place: " + prizeAmounts() + ". The top player in each category gets "
				+ Money.format(host.settings("faction-war").getDouble("category-bonus", 1500))
				+ " more. Everyone who helps the winning faction gets into the Winner's Club until the next war ends.";
	}

	static String minutes(double seconds) {
		long m = Math.round(seconds / 60);
		return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m";
	}

	/** For /event. */
	List<String> status() {
		List<String> lines = new ArrayList<>();
		if (!enabled()) {
			lines.add("⚔️ Faction War: off");
			return lines;
		}
		if (phase == Phase.BATTLE) {
			lines.add("⚔️ Faction War: BATTLE until " + Weekly.when(battleEnd, host.zone()) + " (faction switching locked)");
			factionTotals().forEach((f, t) -> lines.add("   " + factionName.apply(f) + ": " + Math.round(t[0]) + " kills, "
					+ Money.format(t[1]) + " earned, " + minutes(t[2]) + " held, " + Math.round(t[3]) + " service"));
			for (ControlPoint cp : points) lines.add("   🚩 " + cp.label() + ": " + (cp.owner().isEmpty() ? "neutral" : factionName.apply(cp.owner())));
		} else if (phase == Phase.PREP) {
			lines.add("⚔️ Faction War: prep. Battle starts " + Weekly.when(battleStart, host.zone()) + " (switch factions before then)");
		}
		return lines;
	}

	/** Title and text for the Discord board, or null when there's no war to show. Chat uses {@link #status}. */
	String[] board() {
		if (!enabled()) return null;
		if (phase == Phase.BATTLE) {
			Map<String, String> held = new java.util.LinkedHashMap<>();
			for (ControlPoint cp : points) held.put(cp.label(), cp.owner());
			return new String[] {"⚔️ Faction War: battle on",
					battleText(Weekly.when(battleEnd, host.zone()), factionTotals(), held, factionName)};
		}
		if (phase == Phase.PREP) {
			return new String[] {"⚔️ Faction War: prep",
					"-# Battle starts " + Weekly.when(battleStart, host.zone()) + "\n-# Switch factions before then"};
		}
		return null;
	}

	/** The battle in short lines that fit a phone. points: label -> owner ("" is neutral). */
	static String battleText(String ends, Map<String, double[]> totals, Map<String, String> points, Function<String, String> factionName) {
		StringBuilder out = new StringBuilder("-# Until " + ends + "\n-# Faction switching is locked");
		totals.forEach((f, t) -> out.append("\n\n**").append(factionName.apply(f)).append("**\n⚔️ ").append(Math.round(t[0]))
				.append(" · 💰 ").append(Money.format(t[1])).append(" · 🚩 ").append(minutes(t[2])).append(" · 🛠️ ").append(Math.round(t[3])));
		if (totals.isEmpty()) out.append("\n\n*No faction has scored yet.*");
		else out.append("\n-# ⚔️ kills · 💰 earned · 🚩 point time · 🛠️ service");
		if (!points.isEmpty()) out.append("\n\n**Control Points** (color: who holds it)");
		points.forEach((label, owner) -> out.append('\n').append(owner.isEmpty() ? "⚪" : factionName.apply(owner).split(" ", 2)[0]).append(' ').append(label));
		return out.toString();
	}

	// ---------- saving ----------

	void save(ConfigurationSection to) {
		to.set("phase", phase == null ? null : phase.name());
		to.set("battle-start", battleStart);
		to.set("battle-end", battleEnd);
		to.set("posted-day", postedDay);
		List<String> list = new ArrayList<>();
		rows.forEach((k, r) -> list.add(r[0] + "\t" + r[1] + "\t" + r[2] + "\t" + k));
		to.set("rows", list);
		// Service is saved on its own so rows keep their old 3-number format.
		List<String> service = new ArrayList<>();
		rows.forEach((k, r) -> {
			if (r[3] > 0) service.add(r[3] + "\t" + k);
		});
		to.set("service", service);
		List<String> holds = new ArrayList<>();
		factionHold.forEach((f, s) -> holds.add(s + "\t" + f));
		to.set("hold", holds);
		for (ControlPoint cp : points) {
			to.set("owners." + cp.regionId(), cp.owner());
			to.set("capturers." + cp.regionId(), cp.capturers());
		}
	}

	void load(ConfigurationSection from) {
		if (from == null) return;
		try {
			phase = from.getString("phase") == null ? null : Phase.valueOf(from.getString("phase"));
		} catch (IllegalArgumentException e) {
			phase = null;
		}
		battleStart = from.getLong("battle-start");
		battleEnd = from.getLong("battle-end");
		postedDay = from.getInt("posted-day");
		rows.clear();
		for (String line : from.getStringList("rows")) {
			String[] p = line.split("\t", 4);
			if (p.length < 4) continue;
			try {
				rows.put(p[3], new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), 0});
			} catch (NumberFormatException ignored) {
			}
		}
		for (String line : from.getStringList("service")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) rows.computeIfAbsent(p[1], k -> new double[4])[3] = Double.parseDouble(p[0]);
			} catch (NumberFormatException ignored) {
			}
		}
		factionHold.clear();
		for (String line : from.getStringList("hold")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) factionHold.put(p[1], Double.parseDouble(p[0]));
			} catch (NumberFormatException ignored) {
			}
		}
		for (ControlPoint cp : points) {
			cp.owner(from.getString("owners." + cp.regionId(), ""));
			cp.capturers(from.getStringList("capturers." + cp.regionId()));
		}
	}
}
