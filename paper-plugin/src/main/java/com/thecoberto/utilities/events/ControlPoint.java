package com.thecoberto.utilities.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * One permanent Control Point: a generated arena in its own style (a platform with a wool capture
 * ring, a working beacon in the middle whose beam takes the holder's color, and pillars for
 * cover), inside a permanent WorldGuard region where nobody can break, place, blow up or burn
 * anything. Between events it sits neutral (white). During a Control Point event, a faction
 * captures it by having more Fighters in the ring than any other faction for {@code captureSeconds};
 * the faction holding it scores a point every second (see WeeklyEvent). Peaceful players and
 * newbies don't count.
 */
final class ControlPoint {
	/** The capture ring. */
	static final int RADIUS = 4;
	/** The platform, pillars included. */
	static final int ARENA = 8;

	/** An arena style: floor, edge, fill (under the floor), pillar, pillar top. */
	record Theme(Material floor, Material edge, Material fill, Material pillar, Material cap) {
		static Theme of(String id) {
			return switch (id == null ? "" : id.toLowerCase(Locale.ROOT)) {
				// Sandy, like The Oasis.
				case "oasis" -> new Theme(Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.SANDSTONE,
						Material.SANDSTONE_WALL, Material.LANTERN);
				// Mossy ruins out in the wild.
				case "wild" -> new Theme(Material.MOSSY_STONE_BRICKS, Material.MOSSY_COBBLESTONE, Material.COBBLESTONE,
						Material.MOSSY_STONE_BRICK_WALL, Material.SOUL_LANTERN);
				// A dark fortress between the faction HQs.
				case "fortress" -> new Theme(Material.POLISHED_BLACKSTONE_BRICKS, Material.GILDED_BLACKSTONE, Material.BLACKSTONE,
						Material.POLISHED_BLACKSTONE_BRICK_WALL, Material.SOUL_LANTERN);
				default -> new Theme(Material.STONE_BRICKS, Material.CHISELED_STONE_BRICKS, Material.STONE_BRICKS,
						Material.STONE_BRICK_WALL, Material.LANTERN);
			};
		}
	}

	final String name;
	final String themeId;
	private final JavaPlugin plugin;
	private final Function<Player, String> factionOf;
	private final Function<String, String> factionName;
	private Location center;
	private String owner = "";
	private String capturing = "";
	private java.util.List<String> capturers = new java.util.ArrayList<>();
	private int progress;
	int captureSeconds = 10;

	ControlPoint(String name, String themeId, Location center, JavaPlugin plugin, Function<Player, String> factionOf,
			Function<String, String> factionName) {
		this.name = name;
		this.themeId = themeId;
		this.center = center;
		this.plugin = plugin;
		this.factionOf = factionOf;
		this.factionName = factionName;
	}

	Location center() {
		return center;
	}

	String owner() {
		return owner;
	}

	void owner(String owner) {
		this.owner = owner == null ? "" : owner;
	}

	/**
	 * The Fighters who were in the ring when the owner captured the point. They keep earning its
	 * hold time for as long as their faction holds it, even after they walk away.
	 */
	java.util.List<String> capturers() {
		return capturers;
	}

	void capturers(java.util.List<String> names) {
		capturers = new java.util.ArrayList<>(names);
	}

	/** "Oasis Point (110, -60)". */
	String label() {
		return name + " (" + center.getBlockX() + ", " + center.getBlockZ() + ")";
	}

	String regionId() {
		return "cp_" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
	}

	// ---------- building ----------

	/**
	 * Generates the arena on the ground at its spot and protects it. The floor goes on the ground
	 * under the middle (trees and plants ignored); columns are filled down to solid ground (up to 12
	 * blocks) so it doesn't float, and the space above is cleared.
	 */
	void build() {
		Theme t = Theme.of(themeId);
		World w = center.getWorld();
		int x = center.getBlockX(), z = center.getBlockZ();
		Block top = w.getHighestBlockAt(x, z);
		while (top.getY() > w.getMinHeight() && (Tag.LEAVES.isTagged(top.getType()) || Tag.LOGS.isTagged(top.getType())
				|| !top.getType().isSolid())) {
			top = top.getRelative(0, -1, 0);
		}
		int floor = top.getY();
		center = new Location(w, x + 0.5, floor + 1, z + 0.5);
		for (int dx = -ARENA; dx <= ARENA; dx++) {
			for (int dz = -ARENA; dz <= ARENA; dz++) {
				int d = dx * dx + dz * dz;
				if (d > ARENA * ARENA + 2) continue;
				w.getBlockAt(x + dx, floor, z + dz).setType(d > (ARENA - 1) * (ARENA - 1) ? t.edge() : t.floor(), false);
				for (int dy = 1; dy <= 12; dy++) {
					Block below = w.getBlockAt(x + dx, floor - dy, z + dz);
					if (below.getType().isSolid() && !Tag.LEAVES.isTagged(below.getType())) break;
					below.setType(t.fill(), false);
				}
				for (int dy = 1; dy <= 8; dy++) w.getBlockAt(x + dx, floor + dy, z + dz).setType(Material.AIR, false);
			}
		}
		// Pillars for cover at the four diagonals, and a low wall segment between each pair.
		for (int[] c : new int[][] {{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) {
			for (int dy = 1; dy <= 3; dy++) w.getBlockAt(x + c[0], floor + dy, z + c[1]).setType(t.pillar(), false);
			w.getBlockAt(x + c[0], floor + 4, z + c[1]).setType(t.cap(), false);
		}
		for (int[] c : new int[][] {{0, 7}, {0, -7}, {7, 0}, {-7, 0}}) {
			int sx = c[0] == 0 ? 1 : 0, sz = c[1] == 0 ? 1 : 0;
			for (int i = -1; i <= 1; i++) w.getBlockAt(x + c[0] + i * sx, floor + 1, z + c[1] + i * sz).setType(t.pillar(), false);
		}
		// A working beacon: a 3x3 iron base under it, and colored glass above for the beam.
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) w.getBlockAt(x + dx, floor - 1, z + dz).setType(Material.IRON_BLOCK, false);
		}
		w.getBlockAt(x, floor, z).setType(Material.BEACON, false);
		reset();
		protect();
	}

	/** The ring and the beacon glass in the owner's color (white = neutral). */
	void paint() {
		World w = center.getWorld();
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
				if (d <= RADIUS * RADIUS + 1 && d >= (RADIUS - 1) * (RADIUS - 1) + 1) w.getBlockAt(x + dx, y, z + dz).setType(wool, false);
			}
		}
		w.getBlockAt(x, y + 1, z).setType(glass, false);
	}

	/** Back to neutral (start and end of every event). */
	void reset() {
		owner = "";
		capturing = "";
		capturers.clear();
		progress = 0;
		paint();
	}

	void protect() {
		if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return;
		try {
			ControlPointRegion.create(regionId(), center, ARENA + 1);
		} catch (RuntimeException | LinkageError e) {
			plugin.getLogger().warning("Weekly Event: couldn't protect " + name + ": " + e);
		}
	}

	void unprotect() {
		if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return;
		try {
			ControlPointRegion.remove(regionId(), center.getWorld());
		} catch (RuntimeException | LinkageError e) {
			plugin.getLogger().warning("Weekly Event: couldn't unprotect " + name + ": " + e);
		}
	}

	// ---------- capturing ----------

	/** Every second while a Control Point event runs. Returns the faction holding it, or "". */
	/** Names of the Fighters in the ring on the last tick, by faction (hold time is credited to them). */
	final Map<String, java.util.List<String>> inRing = new HashMap<>();

	String tick() {
		Map<String, Integer> present = new HashMap<>();
		inRing.clear();
		for (Player p : center.getWorld().getPlayers()) {
			if (p.getGameMode() == GameMode.SPECTATOR || p.isDead() || !Pvp.isFighter(p)) continue; // Fighters only
			Location l = p.getLocation();
			double dx = l.getX() - center.getX(), dz = l.getZ() - center.getZ();
			if (dx * dx + dz * dz > (RADIUS + 0.5) * (RADIUS + 0.5) || Math.abs(l.getY() - center.getY()) > 3) continue;
			String f = factionOf.apply(p);
			if (!f.isEmpty()) {
				present.merge(f, 1, Integer::sum);
				inRing.computeIfAbsent(f, k -> new java.util.ArrayList<>()).add(p.getName());
			}
		}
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
			nearby(Component.text(factionName.apply(leader) + " is capturing " + name + ": " + progress + "/" + needed, NamedTextColor.YELLOW));
			if (progress >= needed) {
				owner = leader;
				capturers = new java.util.ArrayList<>(inRing.getOrDefault(leader, java.util.List.of()));
				capturing = "";
				progress = 0;
				paint();
				center.getWorld().playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);
				Bukkit.broadcast(Component.text("[Weekly Event] ", NamedTextColor.GOLD)
						.append(Component.text(factionName.apply(owner) + " captured " + label() + "!", NamedTextColor.GREEN)));
			}
		} else if (tie) {
			nearby(Component.text(name + " is contested!", NamedTextColor.RED));
		} else if (!owner.isEmpty()) {
			nearby(Component.text(factionName.apply(owner) + " holds " + name, NamedTextColor.WHITE));
		} else {
			nearby(Component.text(name + " is neutral: Fighters, stand in the ring to capture it", NamedTextColor.GRAY));
		}
		return owner;
	}

	private void nearby(Component message) {
		for (Player p : center.getWorld().getPlayers()) {
			if (p.getLocation().distanceSquared(center) <= 40 * 40) p.sendActionBar(message);
		}
	}
}
