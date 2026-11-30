package com.thecoberto.utilities.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The Control Point for the weekly event: a 9-wide platform with a beacon in the middle, built on the
 * ground at a spot (weekly-event.yml control-point.location, or /weeklyevent setpoint). It starts
 * neutral (white). A faction captures it by having more players standing on it than any other
 * faction for {@code capture-seconds}; then the ring turns their color, and the faction holding it
 * scores a point every second. The area can't be broken or built on while the event runs (a
 * temporary WorldGuard region), and every block it changed is put back when it ends. What it
 * changed is saved, so a restart mid-event still restores it.
 */
final class ControlPoint {
	private static final int RADIUS = 4;
	static final String REGION = "weekly_control_point";

	private final JavaPlugin plugin;
	private final Function<Player, String> factionOf;
	private final Function<String, String> factionName;
	/** world,x,y,z -> original block data, for putting it back. */
	private final Map<String, String> original = new LinkedHashMap<>();
	private Location center;
	private String owner = "";
	private String capturing = "";
	private int progress;
	/** Seconds of standing on it, outnumbering the others, to capture it (weekly-event.yml). */
	int captureSeconds = 10;

	ControlPoint(JavaPlugin plugin, Function<Player, String> factionOf, Function<String, String> factionName) {
		this.plugin = plugin;
		this.factionOf = factionOf;
		this.factionName = factionName;
	}

	String owner() {
		return owner;
	}

	Location center() {
		return center;
	}

	// ---------- building ----------

	/** Builds it at the ground under (x, z). False if the world isn't there. */
	boolean build(World world, int x, int z) {
		restore();
		Block top = world.getHighestBlockAt(x, z);
		int floor = top.getY();
		center = new Location(world, x + 0.5, floor + 1, z + 0.5);
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				if (dx * dx + dz * dz > RADIUS * RADIUS + 1) continue;
				set(world.getBlockAt(x + dx, floor, z + dz), Material.WHITE_CONCRETE);
				for (int dy = 1; dy <= 4; dy++) set(world.getBlockAt(x + dx, floor + dy, z + dz), Material.AIR);
			}
		}
		set(world.getBlockAt(x, floor - 1, z), Material.IRON_BLOCK);
		set(world.getBlockAt(x, floor, z), Material.BEACON);
		owner = "";
		capturing = "";
		progress = 0;
		paint();
		protect(true);
		return true;
	}

	private void set(Block block, Material material) {
		String key = key(block);
		original.putIfAbsent(key, block.getBlockData().getAsString());
		block.setType(material, false);
	}

	/** The ring and the glass over the beacon in the owner's color (white = neutral). */
	private void paint() {
		if (center == null) return;
		World world = center.getWorld();
		int x = center.getBlockX(), y = center.getBlockY() - 1, z = center.getBlockZ();
		Material wool = switch (owner) {
			case "azure" -> Material.BLUE_WOOL;
			case "verdant" -> Material.LIME_WOOL;
			case "crimson" -> Material.RED_WOOL;
			default -> Material.WHITE_WOOL;
		};
		Material glass = switch (owner) {
			case "azure" -> Material.BLUE_STAINED_GLASS;
			case "verdant" -> Material.LIME_STAINED_GLASS;
			case "crimson" -> Material.RED_STAINED_GLASS;
			default -> Material.WHITE_STAINED_GLASS;
		};
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				int d = dx * dx + dz * dz;
				if (d > RADIUS * RADIUS + 1 || d < (RADIUS - 1) * (RADIUS - 1) + 1) continue;
				Block b = world.getBlockAt(x + dx, y, z + dz);
				original.putIfAbsent(key(b), b.getBlockData().getAsString());
				b.setType(wool, false);
			}
		}
		Block g = world.getBlockAt(x, y + 1, z);
		original.putIfAbsent(key(g), g.getBlockData().getAsString());
		g.setType(glass, false);
	}

	/** Puts every changed block back and removes the protection. */
	void restore() {
		protect(false);
		List<Map.Entry<String, String>> entries = new ArrayList<>(original.entrySet());
		java.util.Collections.reverse(entries);
		for (Map.Entry<String, String> e : entries) {
			String[] p = e.getKey().split(",");
			World w = Bukkit.getWorld(p[0]);
			if (w == null) continue;
			try {
				BlockData data = Bukkit.createBlockData(e.getValue());
				w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])).setBlockData(data, false);
			} catch (RuntimeException ignored) {
				// A block type that no longer exists: leave it.
			}
		}
		original.clear();
		center = null;
		owner = "";
	}

	private void protect(boolean on) {
		if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return;
		try {
			if (on && center != null) ControlPointRegion.create(center, RADIUS + 1);
			else ControlPointRegion.remove(center != null ? center.getWorld() : Bukkit.getWorlds().get(0));
		} catch (RuntimeException | LinkageError e) {
			plugin.getLogger().warning("Weekly Event: couldn't " + (on ? "protect" : "unprotect") + " the control point: " + e);
		}
	}

	// ---------- capturing ----------

	/** Every second while the event runs. Returns the faction that holds it (scores a point), or "". */
	String tick() {
		if (center == null) return "";
		Map<String, Integer> present = new HashMap<>();
		for (Player p : center.getWorld().getPlayers()) {
			if (p.getGameMode() == GameMode.SPECTATOR || p.isDead() || !Pvp.isFighter(p)) continue; // Fighters only
			Location l = p.getLocation();
			double dx = l.getX() - center.getX(), dz = l.getZ() - center.getZ();
			if (dx * dx + dz * dz > (RADIUS + 0.5) * (RADIUS + 0.5) || Math.abs(l.getY() - center.getY()) > 3) continue;
			String f = factionOf.apply(p);
			if (!f.isEmpty()) present.merge(f, 1, Integer::sum);
		}
		// The faction with the most players on the point (a tie means contested: nothing moves).
		String leader = "";
		int most = 0;
		boolean tie = false;
		for (Map.Entry<String, Integer> e : present.entrySet()) {
			if (e.getValue() > most) {
				most = e.getValue();
				leader = e.getKey();
				tie = false;
			} else if (e.getValue() == most) {
				tie = true;
			}
		}
		int needed = Math.max(3, captureSeconds);
		if (!leader.isEmpty() && !tie && !leader.equals(owner)) {
			if (!leader.equals(capturing)) {
				capturing = leader;
				progress = 0;
			}
			progress++;
			center.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, center, 6, 1.5, 0.5, 1.5);
			nearby(Component.text(factionName.apply(leader) + " is capturing the point: " + progress + "/" + needed, NamedTextColor.YELLOW));
			if (progress >= needed) {
				owner = leader;
				capturing = "";
				progress = 0;
				paint();
				center.getWorld().playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
				Bukkit.broadcast(Component.text("[Weekly Event] ", NamedTextColor.GOLD)
						.append(Component.text(factionName.apply(owner) + " captured the Control Point!", NamedTextColor.GREEN)));
			}
		} else if (leader.isEmpty() || tie) {
			if (tie) nearby(Component.text("The point is contested!", NamedTextColor.RED));
			else if (!owner.isEmpty()) nearby(Component.text(factionName.apply(owner) + " holds the point", NamedTextColor.WHITE));
		}
		return owner;
	}

	private void nearby(Component message) {
		for (Player p : center.getWorld().getPlayers()) {
			if (p.getLocation().distanceSquared(center) <= 40 * 40) p.sendActionBar(message);
		}
	}

	// ---------- saving ----------

	void save(ConfigurationSection to) {
		to.set("center", center == null ? null : key(center.getBlock()));
		to.set("owner", owner);
		List<String> list = new ArrayList<>();
		original.forEach((k, v) -> list.add(k + "|" + v));
		to.set("original", list);
	}

	void load(ConfigurationSection from) {
		if (from == null) return;
		String c = from.getString("center");
		if (c != null) {
			String[] p = c.split(",");
			World w = Bukkit.getWorld(p[0]);
			if (w != null) center = new Location(w, Integer.parseInt(p[1]) + 0.5, Integer.parseInt(p[2]), Integer.parseInt(p[3]) + 0.5);
		}
		owner = from.getString("owner", "");
		for (String line : from.getStringList("original")) {
			int bar = line.indexOf('|');
			if (bar > 0) original.put(line.substring(0, bar), line.substring(bar + 1));
		}
	}

	private static String key(Block b) {
		return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
	}
}
