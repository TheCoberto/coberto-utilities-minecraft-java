package com.thecoberto.utilities;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Loot crates: Crate, Spooky Crate and Holiday Crate blocks to hide around the
 * map for events. Opening one pops out random loot and the crate disappears;
 * breaking it gives nothing. Operators change what each crate drops with
 * /crates.
 */
public final class Crates implements TabExecutor, Listener {
	/**
	 * model is the server resource pack's look for the crate (custom model data on the block's
	 * item); sparkle is the particle that floats around it so players notice it.
	 */
	private record CrateKind(String key, String name, NamedTextColor color, Particle particle, Material material,
			int model, Particle sparkle) implements SpecialBlocks.Kind {
		@Override public String id() { return key; }
		@Override public String lore() { return "Hide it for players to find. Using it pops out loot."; }
		@Override public Material defaultMaterial() { return material; }
		@Override public boolean dropsItem() { return false; }
		@Override public void use(Player player, Block block, boolean sneak) { instance.open(block, player, this); }

		@Override
		public void placed(Player player, Block block) {
			instance.dress(block, this);
		}

		@Override
		public void removed(Block block) {
			instance.skin.remove(block);
		}
	}

	private static final String HOLIDAY = "holiday_crate";

	/** "Present (red)" from minecraft-heads.com (textures.minecraft.net hash). */
	private static final String PRESENT_TEXTURE = "https://textures.minecraft.net/texture/bd72759dbfb3ad6cc04e13e3b3905bf4b2589a715c70d84627a716d73beb00f4";

	static void presentTexture(Block block) {
		if (!(block.getState() instanceof org.bukkit.block.Skull skull)) return;
		try {
			com.destroystokyo.paper.profile.PlayerProfile profile = Bukkit.createProfile(java.util.UUID.nameUUIDFromBytes("holiday_crate".getBytes()), "HolidayCrate");
			org.bukkit.profile.PlayerTextures textures = profile.getTextures();
			textures.setSkin(java.net.URI.create(PRESENT_TEXTURE).toURL());
			profile.setTextures(textures);
			skull.setPlayerProfile(profile);
			skull.update(true, false);
		} catch (Exception e) {
			Bukkit.getLogger().warning("Crates: couldn't give the Holiday Crate its present look: " + e);
		}
	}

	private static Crates instance;

	private static final class Entry {
		String item; // like minecraft:diamond
		int weight;
		int min;
		int max;

		Entry(String item, int weight, int min, int max) {
			this.item = item;
			this.weight = weight;
			this.min = min;
			this.max = max;
		}
	}

	private static final class Crate {
		int rollsMin;
		int rollsMax;
		List<Entry> loot = new ArrayList<>();
	}

	private final JavaPlugin plugin;
	private final SpecialBlocks blocks;
	private final BlockSkin skin;
	private final Store store;
	private final Map<String, CrateKind> kinds = new LinkedHashMap<>();
	private final Map<String, Crate> crates = new HashMap<>();

	Crates(JavaPlugin plugin, SpecialBlocks blocks) {
		instance = this;
		this.plugin = plugin;
		this.blocks = blocks;
		this.skin = new BlockSkin(plugin);
		for (CrateKind kind : List.of(
				new CrateKind("crate", "Crate", NamedTextColor.GOLD, Particle.HAPPY_VILLAGER, Material.BARREL, 4502, Particle.WAX_ON),
				new CrateKind("spooky_crate", "Spooky Crate", NamedTextColor.DARK_PURPLE, Particle.SOUL, Material.CARVED_PUMPKIN,
						4503, Particle.SOUL_FIRE_FLAME),
				new CrateKind("holiday_crate", "Holiday Crate", NamedTextColor.RED, Particle.TOTEM_OF_UNDYING, Material.RED_CONCRETE,
						4501, Particle.END_ROD))) {
			kinds.put(kind.key(), kind);
			blocks.register(kind);
		}
		store = new Store(plugin, "crates.yml");
		ConfigurationSection section = store.yaml.getConfigurationSection("crates");
		if (section != null) {
			for (String key : section.getKeys(false)) {
				ConfigurationSection c = section.getConfigurationSection(key);
				Crate crate = new Crate();
				crate.rollsMin = Math.max(1, c.getInt("rollsMin", 1));
				crate.rollsMax = Math.max(crate.rollsMin, c.getInt("rollsMax", crate.rollsMin));
				for (Map<?, ?> e : c.getMapList("loot")) {
					int min = Math.max(1, ((Number) e.get("min")).intValue());
					crate.loot.add(new Entry((String) e.get("item"), ((Number) e.get("weight")).intValue(), min,
							Math.max(min, ((Number) e.get("max")).intValue())));
				}
				crates.put(key, crate);
			}
		}
		plugin.getCommand("crates").setExecutor(this);
		plugin.getCommand("crates").setTabCompleter(this);
		Bukkit.getPluginManager().registerEvents(this, plugin);
		Bukkit.getScheduler().runTaskTimer(plugin, this::tickLooks, 40L, 10L);
		Bukkit.getScheduler().runTaskTimer(plugin, this::tickLabels, 40L, 4L);
	}

	// ---------- The crates' looks ----------

	/**
	 * A crate that's a full block gets the resource pack's look (an item display over it, see
	 * {@link BlockSkin}). A Holiday Crate placed as a player head gets a present skin instead.
	 */
	private void dress(Block block, CrateKind kind) {
		if (block.getState() instanceof org.bukkit.block.Skull) {
			if (HOLIDAY.equals(kind.key())) presentTexture(block);
			return;
		}
		if (!block.getType().isOccluding() || !block.getChunk().isEntitiesLoaded()) return;
		ItemStack model = new ItemStack(block.getType());
		model.editMeta(meta -> meta.setCustomModelData(kind.model()));
		skin.add(block, model);
	}

	private int lookTicks;

	/**
	 * Twice a second: a sparkle over each crate with a player around, and Holiday Crates placed as
	 * player heads (the look before 1.33.0) become the block from config.yml. Every 2 seconds any
	 * crate that has no skin gets its skin.
	 */
	private void tickLooks() {
		boolean check = lookTicks++ % 4 == 0;
		// holiday_crate_sparkle was 1.33.0's name for it, when only Holiday Crates sparkled.
		boolean sparkle = plugin.getConfig().getBoolean("crate_sparkle", plugin.getConfig().getBoolean("holiday_crate_sparkle", true));
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (CrateKind kind : kinds.values()) {
			Material material = blocks.material(kind);
			boolean wasHead = HOLIDAY.equals(kind.key()) && material != Material.PLAYER_HEAD;
			for (String key : blocks.placedOf(kind)) {
				Block block = SpecialBlocks.block(key);
				if (block == null || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) continue;
				// Before kindAt, which forgets a crate whose block isn't the one from config.yml.
				if (wasHead && block.getType() == Material.PLAYER_HEAD) block.setType(material, false);
				if (blocks.kindAt(block) != kind) continue;
				if (check && material.isOccluding() && block.getChunk().isEntitiesLoaded() && !skin.has(block)) dress(block, kind);
				if (!sparkle) continue;
				Location center = SpecialBlocks.center(block);
				if (center.getNearbyPlayers(24).isEmpty()) continue;
				block.getWorld().spawnParticle(kind.sparkle(), center.add(random.nextDouble(-0.6, 0.6), random.nextDouble(-0.2, 0.9),
						random.nextDouble(-0.6, 0.6)), 1, 0, 0, 0, 0.005);
			}
		}
	}

	// ---------- The name over a crate you look at ----------

	/** Crate (position key) -> its floating name. Only exists while somebody is looking at the crate. */
	private final Map<String, TextDisplay> labels = new HashMap<>();
	/** Player -> the crate they're looking at. */
	private final Map<UUID, String> looking = new HashMap<>();

	/**
	 * Five times a second: a player looking at a crate from up to 6 blocks sees its name float over
	 * it, like the names of the Oasis animals. The name is a text display only that player is shown;
	 * it isn't saved, and it's removed once nobody looks at the crate.
	 */
	private void tickLabels() {
		Set<String> wanted = new HashSet<>();
		Set<UUID> online = new HashSet<>();
		for (Player player : Bukkit.getOnlinePlayers()) {
			UUID id = player.getUniqueId();
			online.add(id);
			Block block = player.getTargetBlockExact(6);
			CrateKind kind = block != null && blocks.kindAt(block) instanceof CrateKind k ? k : null;
			String key = kind == null ? null : SpecialBlocks.key(block);
			String old = looking.get(id);
			if (!Objects.equals(old, key)) {
				TextDisplay before = old == null ? null : labels.get(old);
				if (before != null && before.isValid()) player.hideEntity(plugin, before);
				if (key == null) looking.remove(id);
				else looking.put(id, key);
			}
			if (key == null) continue;
			wanted.add(key);
			TextDisplay label = labels.get(key);
			if (label == null || !label.isValid()) {
				label = block.getWorld().spawn(block.getLocation().add(0.5, 1.35, 0.5), TextDisplay.class, text -> {
					text.text(Component.text(kind.name(), kind.color()));
					text.setBillboard(Display.Billboard.CENTER);
					text.setShadowed(true);
					text.setVisibleByDefault(false);
					text.setPersistent(false);
				});
				labels.put(key, label);
			}
			if (!player.canSee(label)) player.showEntity(plugin, label);
		}
		looking.keySet().retainAll(online);
		labels.entrySet().removeIf(e -> {
			if (wanted.contains(e.getKey())) return false;
			e.getValue().remove();
			return true;
		});
	}

	/** A skin whose crate went away while its entities weren't loaded is removed when they load. */
	@EventHandler
	public void onEntitiesLoad(EntitiesLoadEvent event) {
		for (Entity entity : event.getEntities()) {
			Block block = skin.blockOf(entity);
			if (block != null && !(blocks.kindAt(block) instanceof CrateKind)) entity.remove();
		}
	}

	private void save() {
		store.yaml.set("crates", null);
		crates.forEach((key, crate) -> {
			store.yaml.set("crates." + key + ".rollsMin", crate.rollsMin);
			store.yaml.set("crates." + key + ".rollsMax", crate.rollsMax);
			List<Map<String, Object>> loot = new ArrayList<>();
			for (Entry e : crate.loot) loot.add(Map.of("item", e.item, "weight", e.weight, "min", e.min, "max", e.max));
			store.yaml.set("crates." + key + ".loot", loot);
		});
		store.save();
	}

	private static List<Entry> commonLoot() {
		return new ArrayList<>(List.of(
				new Entry("minecraft:diamond", 20, 1, 3),
				new Entry("minecraft:emerald", 25, 2, 6),
				new Entry("minecraft:gold_ingot", 30, 3, 8),
				new Entry("minecraft:golden_carrot", 30, 4, 12),
				new Entry("minecraft:totem_of_undying", 6, 1, 1),
				new Entry("minecraft:shulker_box", 4, 1, 1),
				new Entry("minecraft:elytra", 1, 1, 1),
				// Mace parts
				new Entry("minecraft:heavy_core", 1, 1, 1),
				new Entry("minecraft:breeze_rod", 3, 1, 3)));
	}

	private static Crate defaults(String key) {
		Crate crate = new Crate();
		crate.loot = commonLoot();
		switch (key) {
			case "spooky_crate" -> {
				crate.rollsMin = 3;
				crate.rollsMax = 5;
				crate.loot.add(new Entry("minecraft:carved_pumpkin", 15, 1, 2));
				crate.loot.add(new Entry("minecraft:jack_o_lantern", 10, 1, 2));
			}
			case "holiday_crate" -> {
				crate.rollsMin = 3;
				crate.rollsMax = 5;
				crate.loot.add(new Entry("minecraft:cookie", 15, 4, 12));
				crate.loot.add(new Entry("minecraft:snowball", 15, 8, 16));
			}
			default -> {
				crate.rollsMin = 2;
				crate.rollsMax = 4;
			}
		}
		return crate;
	}

	private Crate crate(String key) {
		return crates.computeIfAbsent(key, Crates::defaults);
	}

	private static Component itemName(Material material) {
		return Component.translatable(material.translationKey());
	}

	// ---------- Opening a crate ----------

	/** Told about every opened crate (the weekly Crate Hunt counts them). Main thread. */
	public static java.util.function.BiConsumer<Player, Block> onOpen;

	private void open(Block block, Player player, CrateKind kind) {
		Crate crate = crate(kind.key());
		if (onOpen != null) {
			try {
				onOpen.accept(player, block);
			} catch (RuntimeException e) {
				Bukkit.getLogger().warning("Crates: the open listener failed: " + e);
			}
		}
		Location center = SpecialBlocks.center(block);
		block.setType(Material.AIR);
		blocks.remove(block);
		block.getWorld().playSound(center, Sound.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 1f, 1f);
		block.getWorld().playSound(center, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.BLOCKS, 0.6f, 1.4f);
		block.getWorld().spawnParticle(kind.particle(), center, 20, 0.4, 0.4, 0.4, 0.05);

		List<Component> found = new ArrayList<>();
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (Entry drop : roll(crate, random)) {
			Material material = Material.matchMaterial(drop.item);
			if (material == null || !material.isItem() || material.isAir()) continue;
			int amount = drop.min + random.nextInt(drop.max - drop.min + 1);
			int left = amount;
			while (left > 0) {
				int count = Math.min(left, material.getMaxStackSize());
				block.getWorld().dropItemNaturally(center, new ItemStack(material, count));
				left -= count;
			}
			found.add(Component.text(amount + "x ").append(itemName(material)));
			if (material == Material.ELYTRA || material == Material.HEAVY_CORE) {
				Bukkit.broadcast(Component.text(player.getName() + " found ", NamedTextColor.GOLD)
						.append(itemName(material).color(NamedTextColor.LIGHT_PURPLE))
						.append(Component.text(" in a " + kind.name() + "!", NamedTextColor.GOLD)));
			}
		}

		Component message = Component.text(kind.name() + ":", kind.color()).append(Component.text(" You found ", NamedTextColor.WHITE));
		if (found.isEmpty()) message = message.append(Component.text("nothing... it was empty!"));
		for (int i = 0; i < found.size(); i++) {
			if (i > 0) message = message.append(Component.text(", "));
			message = message.append(found.get(i));
		}
		player.sendMessage(message);
	}

	private static List<Entry> roll(Crate crate, ThreadLocalRandom random) {
		List<Entry> drops = new ArrayList<>();
		int total = crate.loot.stream().mapToInt(e -> Math.max(0, e.weight)).sum();
		if (total <= 0) return drops;
		int rolls = crate.rollsMin + random.nextInt(crate.rollsMax - crate.rollsMin + 1);
		for (int i = 0; i < rolls; i++) {
			int pick = random.nextInt(total);
			for (Entry entry : crate.loot) {
				if (entry.weight <= 0) continue;
				pick -= entry.weight;
				if (pick < 0) {
					drops.add(entry);
					break;
				}
			}
		}
		return drops;
	}

	// ---------- Commands (/crates) ----------

	private static Component prefix() {
		return Msg.prefix("Crates:", NamedTextColor.GOLD);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (args.length == 0) {
			Component text = Component.text("Loot Crates", NamedTextColor.GOLD)
					.append(Component.text(": click one to see and change what it drops. Get them with /utilitiesgive.", NamedTextColor.WHITE));
			for (CrateKind kind : kinds.values()) {
				text = text.append(Component.text("\n ")).append(Msg.button("[" + kind.name() + "]", kind.color(), "/crates " + kind.key(), true));
			}
			sender.sendMessage(text);
			return true;
		}
		CrateKind kind = kinds.get(args[0].toLowerCase(Locale.ROOT));
		if (kind == null) {
			Msg.error(sender, "There's no crate called that. Use crate, spooky_crate or holiday_crate.");
			return true;
		}
		if (args.length == 1) {
			show(sender, kind);
			return true;
		}
		Crate crate = crate(kind.key());
		switch (args[1].toLowerCase(Locale.ROOT)) {
			case "add" -> {
				if (args.length < 4 || args.length > 6) return false;
				Material material = Material.matchMaterial(args[2]);
				Integer weight = Msg.parseInt(args[3], 0, 1_000_000);
				Integer min = args.length >= 5 ? Msg.parseInt(args[4], 1, 10_000) : Integer.valueOf(1);
				Integer max = args.length == 6 ? Msg.parseInt(args[5], 1, 10_000) : min;
				if (material == null || !material.isItem() || material.isAir()) {
					Msg.error(sender, "No item called " + args[2] + ".");
					return true;
				}
				if (weight == null || min == null || max == null) return false;
				if (min > max) {
					Msg.error(sender, "The least amount can't be more than the most.");
					return true;
				}
				String id = material.getKey().toString();
				Entry entry = crate.loot.stream().filter(e -> e.item.equals(id)).findFirst().orElse(null);
				if (entry == null) crate.loot.add(entry = new Entry(id, weight, min, max));
				else {
					entry.weight = weight;
					entry.min = min;
					entry.max = max;
				}
				save();
				sender.sendMessage(prefix().append(Component.text(kind.name() + " now drops ")).append(itemName(material))
						.append(Component.text(" (" + chance(crate, entry) + " each pick).")));
			}
			case "remove" -> {
				if (args.length != 3) return false;
				Material material = Material.matchMaterial(args[2]);
				String id = material == null ? args[2] : material.getKey().toString();
				if (!crate.loot.removeIf(e -> e.item.equals(id))) {
					Msg.error(sender, "The " + kind.name() + " doesn't drop that.");
					return true;
				}
				save();
				sender.sendMessage(prefix().append(Component.text("Removed "))
						.append(material == null ? Component.text(id) : itemName(material))
						.append(Component.text(" from the " + kind.name() + ".")));
			}
			case "items" -> {
				if (args.length != 4) return false;
				Integer a = Msg.parseInt(args[2], 1, 27);
				Integer b = Msg.parseInt(args[3], 1, 27);
				if (a == null || b == null) return false;
				crate.rollsMin = Math.min(a, b);
				crate.rollsMax = Math.max(a, b);
				save();
				sender.sendMessage(prefix().append(Component.text(kind.name() + " now gives " + crate.rollsMin + "-" + crate.rollsMax + " items.")));
			}
			case "reset" -> {
				crates.put(kind.key(), defaults(kind.key()));
				save();
				sender.sendMessage(prefix().append(Component.text(kind.name() + " reset to the default loot.")));
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private void show(CommandSender sender, CrateKind kind) {
		Crate crate = crate(kind.key());
		String cmd = "/crates " + kind.key();
		Component text = Component.text(kind.name(), kind.color())
				.append(Component.text(" gives " + crate.rollsMin + "-" + crate.rollsMax + " items when opened. Each item is picked by chance.", NamedTextColor.WHITE));
		for (Entry entry : crate.loot) {
			Material material = Material.matchMaterial(entry.item);
			Component name = material == null ? Component.text(entry.item) : itemName(material);
			String amount = entry.min == entry.max ? "" + entry.min : entry.min + "-" + entry.max;
			text = text.append(Component.text("\n "))
					.append(name.append(Component.text(" x" + amount)).color(NamedTextColor.YELLOW)
							.clickEvent(ClickEvent.suggestCommand(cmd + " add " + entry.item + " " + entry.weight + " " + entry.min + " " + entry.max))
							.hoverEvent(HoverEvent.showText(Component.text("Click to change it: weight, then least and most amount"))))
					.append(Component.text(" " + chance(crate, entry) + " each pick (weight " + entry.weight + ") ", NamedTextColor.GRAY))
					.append(Msg.button("[x]", NamedTextColor.RED, cmd + " remove " + entry.item, "Remove it", false));
		}
		text = text.append(Component.text("\n "))
				.append(Msg.button("[+ Add item]", NamedTextColor.DARK_GREEN, cmd + " add ", cmd + " add <item> <weight> [min] [max]", false))
				.append(Component.text(" "))
				.append(Msg.button("[Items per crate]", NamedTextColor.AQUA, cmd + " items " + crate.rollsMin + " " + crate.rollsMax, cmd + " items <least> <most>", false))
				.append(Component.text(" "))
				.append(Msg.button("[Reset]", NamedTextColor.RED, cmd + " reset", "Put the loot back to the defaults", false));
		sender.sendMessage(text);
	}

	private static String chance(Crate crate, Entry entry) {
		int total = crate.loot.stream().mapToInt(e -> Math.max(0, e.weight)).sum();
		if (total <= 0 || entry.weight <= 0) return "0%";
		double pct = entry.weight * 100.0 / total;
		return String.format(Locale.US, pct < 1 ? "%.2f%%" : "%.1f%%", pct);
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (args.length == 1) return Msg.matching(new ArrayList<>(kinds.keySet()), args[0]);
		if (args.length == 2) return Msg.matching(List.of("add", "remove", "items", "reset"), args[1]);
		if (args.length == 3 && args[1].equalsIgnoreCase("remove")) {
			Crate crate = crates.get(args[0].toLowerCase(Locale.ROOT));
			return crate == null ? List.of() : Msg.matching(crate.loot.stream().map(e -> e.item).toList(), args[2]);
		}
		if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
			String typed = args[2].toLowerCase(Locale.ROOT).replace("minecraft:", "");
			return java.util.Arrays.stream(Material.values()).filter(m -> m.isItem() && !m.isAir() && !m.isLegacy())
					.map(m -> m.getKey().getKey()).filter(k -> k.startsWith(typed)).limit(50).toList();
		}
		return List.of();
	}
}
