package com.thecoberto.utilities.events;

import com.thecoberto.utilities.ClaimPlaceGuard;
import com.thecoberto.utilities.SpecialBlocks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The weekly Crate Drop: once a week, last week's unopened crates are taken away and a fresh set is
 * hidden around the world (on solid ground, never in water or in or near a claim or WorldGuard
 * region, except the allowed regions). Posted
 * on Discord with who found the most last week. Main thread only.
 */
final class CrateDrop {
	private final Host host;
	private final SpecialBlocks blocks;
	private long nextDrop;
	private final Set<String> placed = new HashSet<>();
	/** Player -> crates found since the last drop (Holiday and Spooky Crates count 2). */
	private final Map<String, Integer> finders = new LinkedHashMap<>();

	CrateDrop(Host host, SpecialBlocks blocks) {
		this.host = host;
		this.blocks = blocks;
	}

	boolean enabled() {
		return host.settings("crate-drop").getBoolean("enabled", true);
	}

	private Weekly schedule() {
		return Weekly.of(host.settings("crate-drop"), "SATURDAY", "20:00", host.zone());
	}

	long nextDrop() {
		return nextDrop;
	}

	int left() {
		return placed.size();
	}

	/** Every 30 seconds. */
	void tick(long now) {
		if (!enabled()) return;
		if (nextDrop == 0) {
			nextDrop = schedule().next(now);
			host.save();
			return;
		}
		if (now >= nextDrop) drop();
	}

	/** Takes away last week's crates, hides new ones, posts it. Also staff: /weeklyevent crates drop. */
	void drop() {
		long now = Instant.now().getEpochSecond();
		// Last week's results first.
		if (!finders.isEmpty()) {
			List<Map.Entry<String, Integer>> ranked = new ArrayList<>(finders.entrySet());
			ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
			StringBuilder out = new StringBuilder();
			String[] medals = {"🥇", "🥈", "🥉"};
			for (int i = 0; i < ranked.size() && i < 3; i++) {
				out.append(medals[i]).append(" **").append(ranked.get(i).getKey()).append("**: ").append(ranked.get(i).getValue())
						.append(ranked.get(i).getValue() == 1 ? " crate" : " crates").append('\n');
			}
			host.update("🎁 Last week's top crate hunters", out.toString(), 0xE67E22, false);
			host.champion(ranked.get(0).getKey(), "Crate Drop");
			host.history("🎁 Crate Drop: 🥇 " + ranked.get(0).getKey() + " (" + ranked.get(0).getValue() + ")");
		}
		finders.clear();
		clear();
		int count = place();
		nextDrop = schedule().next(now);
		host.save();
		host.update("🎁 New crates have dropped!", count + " fresh crates (Holiday and Spooky Crates count double) are hidden around the world, up to about "
				+ host.settings("crate-drop").getInt("radius", 1500) + " blocks from The Oasis. Find them before anyone else does!\n"
				+ "Unopened crates disappear at the next drop: " + Weekly.when(nextDrop, host.zone()) + ".", 0xE67E22, true);
		host.broadcast(Component.text(count + " new crates have dropped around the world! Go find them.", NamedTextColor.GOLD));
		host.fanfare("🎁 Crates Dropped!", NamedTextColor.GOLD, count + " crates are hidden around the world", "entity.player.levelup");
	}

	private void clear() {
		for (String key : placed) {
			Block b = SpecialBlocks.block(key);
			if (b != null && blocks.kindAt(b) != null) {
				b.setType(Material.AIR);
				blocks.remove(b);
			}
		}
		placed.clear();
	}

	private int place() {
		ConfigurationSection s = host.settings("crate-drop");
		World world = Bukkit.getWorld(s.getString("world", "world"));
		if (world == null) return 0;
		int cx = s.getInt("center-x", 110), cz = s.getInt("center-z", -230), radius = Math.max(100, s.getInt("radius", 1500));
		// The seasonal ones by month: October Spooky, November Spooky and Holiday, December and January Holiday.
		int base = s.getInt("crates", 6), seasonal = s.getInt("seasonal-crates", 6);
		int month = java.time.ZonedDateTime.now(host.zone()).getMonthValue();
		List<SpecialBlocks.Kind> kinds = new ArrayList<>();
		SpecialBlocks.Kind normal = blocks.kinds().get("crate"), holiday = blocks.kinds().get("holiday_crate"), spooky = blocks.kinds().get("spooky_crate");
		for (int i = 0; i < seasonal; i++) {
			SpecialBlocks.Kind k = switch (month) {
				case 10 -> spooky;
				case 11 -> i % 2 == 0 ? spooky : holiday;
				case 12, 1 -> holiday;
				default -> normal;
			};
			kinds.add(k == null ? normal : k);
		}
		for (int i = 0; i < base; i++) kinds.add(normal);
		// Not in or near a claim or a WorldGuard region (faction HQs, the Market...), except allowed ones.
		int buffer = Math.max(0, s.getInt("claim-buffer", 20));
		boolean worldGuard = Bukkit.getPluginManager().isPluginEnabled("WorldGuard");
		Set<String> allowed = new HashSet<>();
		for (String r : s.getStringList("allowed-regions")) allowed.add(r.toLowerCase(java.util.Locale.ROOT));
		int done = 0;
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (int tries = 0; tries < 800 && done < kinds.size(); tries++) {
			// Spread out: a random spot in a ring at least 150 blocks from The Oasis.
			double angle = random.nextDouble() * Math.PI * 2, dist = 150 + random.nextDouble() * (radius - 150);
			int x = cx + (int) (Math.cos(angle) * dist), z = cz + (int) (Math.sin(angle) * dist);
			// Only land that's been explored (generated): looking up the ground in a new chunk generates it
			// on the spot, and placing a block in a half-made chunk crashed (Paper 26.3).
			if (!world.isChunkGenerated(x >> 4, z >> 4)) continue;
			world.getChunkAt(x >> 4, z >> 4).load(false);
			Block top = world.getHighestBlockAt(x, z);
			Material m = top.getType();
			if (!m.isSolid() || Tag.LEAVES.isTagged(m) || Tag.ICE.isTagged(m) || m.name().contains("GLASS")) continue;
			if (top.getY() < 55 || top.getY() > 160) continue;
			Block spot = top.getRelative(0, 1, 0);
			if (!spot.getType().isAir() || ClaimPlaceGuard.claimedNear(spot.getLocation(), buffer)) continue;
			if (worldGuard && CrateRegions.blocked(spot, buffer, allowed)) continue;
			SpecialBlocks.Kind kind = kinds.get(done);
			if (kind == null) continue;
			blocks.placeAt(kind, spot);
			placed.add(SpecialBlocks.key(spot));
			done++;
		}
		host.plugin().getLogger().info("Weekly Event: Crate Drop placed " + done + " crates.");
		return done;
	}

	/** A crate was opened: a drop crate counts for the finder. */
	void opened(Player player, Block block) {
		String key = SpecialBlocks.key(block);
		if (!placed.remove(key)) return;
		SpecialBlocks.Kind found = blocks.kindAt(block);
		boolean isHoliday = found != null && !"crate".equals(found.id()); // Holiday and Spooky Crates count double
		finders.merge(player.getName(), isHoliday ? 2 : 1, Integer::sum);
		host.save();
		player.sendMessage(Component.text("[Weekly Event] ", NamedTextColor.GOLD).append(Component.text("You found a Crate Drop crate! "
				+ placed.size() + " left out there this week.", NamedTextColor.GREEN)));
	}

	List<String> status() {
		List<String> lines = new ArrayList<>();
		if (!enabled()) {
			lines.add("🎁 Crate Drop: off");
			return lines;
		}
		lines.add("🎁 Crate Drop: " + placed.size() + " crates still hidden. Next drop " + (nextDrop == 0 ? "soon" : Weekly.when(nextDrop, host.zone())));
		return lines;
	}

	void save(ConfigurationSection to) {
		to.set("next-drop", nextDrop);
		to.set("placed", new ArrayList<>(placed));
		List<String> list = new ArrayList<>();
		finders.forEach((n, c) -> list.add(c + "\t" + n));
		to.set("finders", list);
	}

	void load(ConfigurationSection from) {
		if (from == null) return;
		nextDrop = from.getLong("next-drop");
		placed.clear();
		placed.addAll(from.getStringList("placed"));
		finders.clear();
		for (String line : from.getStringList("finders")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) finders.put(p[1], Integer.parseInt(p[0]));
			} catch (NumberFormatException ignored) {
			}
		}
	}
}
