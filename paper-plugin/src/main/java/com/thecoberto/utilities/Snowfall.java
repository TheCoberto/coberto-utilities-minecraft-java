package com.thecoberto.utilities;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Snow;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/**
 * Snowfall: winter in the temperate biomes of the main world, like the Bedrock add-on.
 *
 * <p>{@code /snowfall on} writes a datapack (world/datapacks/coberto-snowfall) that copies the
 * server's own vanilla biome files for the biomes in snowfall.yml and makes them cold. Minecraft
 * only reads biomes at startup, so it takes effect after a restart: then snow really falls (on
 * Java; Bedrock players through Geyser probably still see rain) and piles up like in a snowy
 * biome. While it's on, ice is never allowed to form in those biomes.
 *
 * <p>{@code /snowfall off} removes the datapack (again: restart) and starts the Thaw: near
 * players, snow layers open to the sky in those biomes melt bit by bit. Full snow blocks, packed
 * and blue ice, and anything under a roof are left alone. The Thaw stops by itself after
 * thaw-days, or with {@code /snowfall thaw off}.
 */
final class Snowfall implements CommandExecutor, TabCompleter, Listener {
	static final String PACK = "coberto-snowfall";
	private static final List<String> DEFAULT_BIOMES = List.of(
			"plains", "sunflower_plains", "meadow", "cherry_grove",
			"forest", "flower_forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "pale_garden",
			"taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga",
			"windswept_hills", "windswept_gravelly_hills", "windswept_forest",
			"swamp", "mangrove_swamp", "river", "beach", "stony_shore");

	private final JavaPlugin plugin;
	private final Store store;
	/** Whether the datapack was there when the server started, i.e. it's really snowing now. */
	private final boolean active;

	Snowfall(JavaPlugin plugin) {
		this.plugin = plugin;
		this.store = new Store(plugin, "snowfall.yml");
		store.yaml.addDefault("enabled", false);
		store.yaml.addDefault("biomes", DEFAULT_BIOMES);
		store.yaml.addDefault("accumulation-height", 3);
		store.yaml.addDefault("thaw-until", 0L);
		store.yaml.addDefault("thaw-days", 7);
		store.yaml.addDefault("thaw-columns-per-player", 24);
		store.yaml.addDefault("thaw-radius", 48);
		store.yaml.options().copyDefaults(true);
		store.save();

		active = packFolder().isDirectory();
		World world = mainWorld();
		if (active && world != null) setAccumulation(world, store.yaml.getInt("accumulation-height"));
		if (active != store.yaml.getBoolean("enabled")) {
			plugin.getLogger().info("Snowfall: " + (active ? "snowing" : "not snowing") + " until the next restart (set to "
					+ (store.yaml.getBoolean("enabled") ? "on" : "off") + ").");
		}

		plugin.getCommand("snowfall").setExecutor(this);
		plugin.getCommand("snowfall").setTabCompleter(this);
		Bukkit.getPluginManager().registerEvents(this, plugin);
		Bukkit.getScheduler().runTaskTimer(plugin, this::thawTick, 200L, 40L);
	}

	// ---------------------------------------------------------------- the biomes

	private Set<String> biomes() {
		return Set.copyOf(store.yaml.getStringList("biomes").stream().map(s -> s.toLowerCase(Locale.ROOT).replace("minecraft:", "")).toList());
	}

	private boolean snowfallBiome(Block block) {
		return biomes().contains(block.getBiome().getKey().getKey());
	}

	private static World mainWorld() {
		return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
	}

	private File packFolder() {
		World world = mainWorld();
		File root = world != null ? world.getWorldFolder() : new File(Bukkit.getWorldContainer(), "world");
		// From 26.x the world folder is the dimension's (world/dimensions/minecraft/overworld);
		// datapacks live next to level.dat, so walk up to it.
		for (File f = root; f != null; f = f.getParentFile()) {
			if (new File(f, "level.dat").isFile()) {
				root = f;
				break;
			}
		}
		return new File(new File(root, "datapacks"), PACK);
	}

	/** Ice never forms in a Snowfall biome while it's snowing: frozen rivers and ponds are a mess. */
	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	public void onForm(BlockFormEvent event) {
		if (!active || event.getNewState().getType() != Material.ICE) return;
		if (event.getBlock().getWorld() != mainWorld()) return;
		if (snowfallBiome(event.getBlock())) event.setCancelled(true);
	}

	@SuppressWarnings({"deprecation", "removal"})
	private void setAccumulation(World world, int layers) {
		try {
			world.setGameRule(GameRule.SNOW_ACCUMULATION_HEIGHT, Math.max(1, Math.min(8, layers)));
		} catch (Throwable t) {
			plugin.getLogger().warning("Snowfall: couldn't set the snow accumulation game rule: " + t);
		}
	}

	// ---------------------------------------------------------------- the datapack

	/** Writes the datapack: each biome's vanilla file from the server jar, made cold. */
	private int writePack() throws IOException {
		File folder = packFolder();
		deletePack();
		File biomeDir = new File(folder, "data/minecraft/worldgen/biome");
		biomeDir.mkdirs();
		ClassLoader server = Bukkit.getServer().getClass().getClassLoader();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		int written = 0;
		for (String biome : biomes()) {
			try (InputStream in = server.getResourceAsStream("data/minecraft/worldgen/biome/" + biome + ".json")) {
				if (in == null) {
					plugin.getLogger().warning("Snowfall: no vanilla biome file for " + biome + ", skipped.");
					continue;
				}
				JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				json.addProperty("temperature", 0.0);
				json.addProperty("has_precipitation", true);
				json.remove("temperature_modifier");
				Files.writeString(new File(biomeDir, biome + ".json").toPath(), gson.toJson(json), StandardCharsets.UTF_8);
				written++;
			}
		}
		int format = dataPackFormat(server);
		JsonObject pack = new JsonObject();
		pack.addProperty("description", "Coberto's Snowfall: snow in temperate biomes (made by /snowfall)");
		pack.addProperty("pack_format", format);
		pack.addProperty("min_format", format);
		pack.addProperty("max_format", format);
		JsonObject meta = new JsonObject();
		meta.add("pack", pack);
		Files.writeString(new File(folder, "pack.mcmeta").toPath(), gson.toJson(meta), StandardCharsets.UTF_8);
		return written;
	}

	/** The server's data pack format, from version.json in its jar. */
	private int dataPackFormat(ClassLoader server) {
		try (InputStream in = server.getResourceAsStream("version.json")) {
			if (in != null) {
				JsonObject packVersion = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
						.getAsJsonObject().getAsJsonObject("pack_version");
				for (String key : List.of("data_major", "data")) {
					JsonElement value = packVersion == null ? null : packVersion.get(key);
					if (value != null && value.isJsonPrimitive()) return value.getAsInt();
				}
			}
		} catch (Exception e) {
			plugin.getLogger().warning("Snowfall: couldn't read the data pack format: " + e);
		}
		return 48;
	}

	private void deletePack() throws IOException {
		File folder = packFolder();
		if (!folder.exists()) return;
		try (Stream<java.nio.file.Path> walk = Files.walk(folder.toPath())) {
			for (java.nio.file.Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
		}
	}

	// ---------------------------------------------------------------- the Thaw

	private boolean thawing() {
		return !active && System.currentTimeMillis() < store.yaml.getLong("thaw-until");
	}

	/** Every 2 seconds: near each player, a few random columns lose a snow layer if open to the sky. */
	private void thawTick() {
		if (!thawing()) return;
		World world = mainWorld();
		if (world == null) return;
		Set<String> biomes = biomes();
		int columns = store.yaml.getInt("thaw-columns-per-player", 24);
		int radius = store.yaml.getInt("thaw-radius", 48);
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (Player player : world.getPlayers()) {
			int px = player.getLocation().getBlockX(), pz = player.getLocation().getBlockZ();
			for (int i = 0; i < columns; i++) {
				int x = px + random.nextInt(-radius, radius + 1), z = pz + random.nextInt(-radius, radius + 1);
				if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
				Block top = world.getHighestBlockAt(x, z, HeightMap.WORLD_SURFACE);   // the top block, snow layers included: open to the sky
				if (top.getType() != Material.SNOW) continue;
				if (!biomes.contains(top.getBiome().getKey().getKey())) continue;
				Snow snow = (Snow) top.getBlockData();
				if (snow.getLayers() > 1) {
					snow.setLayers(snow.getLayers() - 1);
					top.setBlockData(snow, false);
				} else {
					top.setType(Material.AIR, false);
				}
			}
		}
	}

	// ---------------------------------------------------------------- /snowfall

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
		switch (sub) {
			case "on" -> {
				try {
					int n = writePack();
					store.yaml.set("enabled", true);
					store.yaml.set("thaw-until", 0L);
					store.save();
					sender.sendMessage(Component.text("Snowfall is on: " + n + " biomes will snow. ", NamedTextColor.AQUA)
							.append(Component.text("Restart the server to start the snow.", NamedTextColor.YELLOW)));
				} catch (IOException e) {
					sender.sendMessage(Component.text("Couldn't write the Snowfall datapack: " + e.getMessage(), NamedTextColor.RED));
				}
			}
			case "off" -> {
				try {
					deletePack();
				} catch (IOException e) {
					sender.sendMessage(Component.text("Couldn't remove the Snowfall datapack: " + e.getMessage(), NamedTextColor.RED));
					return true;
				}
				int days = store.yaml.getInt("thaw-days", 7);
				store.yaml.set("enabled", false);
				store.yaml.set("thaw-until", System.currentTimeMillis() + Duration.ofDays(days).toMillis());
				store.save();
				sender.sendMessage(Component.text("Snowfall is off. ", NamedTextColor.GOLD)
						.append(Component.text("Restart the server to stop the snow; then the Thaw melts snow near players for " + days + " days.", NamedTextColor.YELLOW)));
			}
			case "thaw" -> {
				boolean on = args.length < 2 || !args[1].equalsIgnoreCase("off");
				long until = on ? System.currentTimeMillis() + Duration.ofDays(store.yaml.getInt("thaw-days", 7)).toMillis() : 0L;
				store.yaml.set("thaw-until", until);
				store.save();
				sender.sendMessage(Component.text(on ? (active ? "The Thaw starts once Snowfall is off and the server has restarted."
						: "The Thaw is melting snow near players.") : "The Thaw is off.", NamedTextColor.GOLD));
			}
			default -> {
				boolean enabled = store.yaml.getBoolean("enabled");
				String now = active ? "snowing" : thawing() ? "thawing" : "off";
				String pending = enabled != active ? " (set to " + (enabled ? "on" : "off") + "; restart to apply)" : "";
				sender.sendMessage(Component.text("Snowfall: " + now + pending + ". " + biomes().size() + " biomes, snow up to "
						+ store.yaml.getInt("accumulation-height") + " layers.", NamedTextColor.AQUA));
				sender.sendMessage(Component.text("/" + label + " on | off | thaw [off]", NamedTextColor.GRAY));
			}
		}
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (args.length == 1) return Msg.matching(List.of("status", "on", "off", "thaw"), args[0]);
		if (args.length == 2 && args[0].equalsIgnoreCase("thaw")) return Msg.matching(List.of("on", "off"), args[1]);
		return List.of();
	}
}
