package com.thecoberto.utilities;

import com.thecoberto.utilities.events.WeeklyEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Witch;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * What the Face Moon does while it's up: one mood a night, good, bad or odd. Moods only touch players
 * in survival in the moon's world, and the bad ones leave safe zones alone. The mood ends when the
 * face goes away; if the face comes back the same night, so does the same mood.
 * Settings are in face-moon.yml under moods.
 */
final class MoonMoods implements Listener {
	enum Mood {
		LUCKY(false, 14, "&a&oThe moon likes you tonight. &7(Luck, and better mob drops)"),
		BIG_BRAIN(false, 13, "&b&oThe moon is sharing its thoughts. &7(Double XP from mobs and mining)"),
		PAYDAY(false, 13, "&6&oThe moon is feeling generous. &7(Monsters drop money)"),
		WITCHING_HOUR(true, 8, "&5&oThe Witching Hour has begun. &7(Many more witches, with better drops)"),
		ALL_EYES(true, 8, "&8&oAll eyes are on you."),
		MUTANT(true, 6, "&4&oSomething big is crawling out from under the moon."),
		FRIGHT(true, 8, ""), // no message: nobody believes whoever it happens to
		TAX(false, 30, "&e&oThe moon has collected its tax.");

		final boolean bad;
		final double weight;
		final String message;

		Mood(boolean bad, double weight, String message) {
			this.bad = bad;
			this.weight = weight;
			this.message = message;
		}

		String id() { return name().toLowerCase(Locale.ROOT); }

		static Mood of(String id) {
			for (Mood m : values()) if (m.id().equalsIgnoreCase(id)) return m;
			return null;
		}
	}

	private static final int LUCK_TICKS = 20 * 60 * 20;

	private final JavaPlugin plugin;
	private final Store store;
	private final Supplier<World> world;
	private final boolean worldGuard;
	private Mood mood; // null when the face is down or has no mood

	// Tonight only.
	private final Set<UUID> lucky = new HashSet<>();
	private final Map<UUID, Double> paid = new HashMap<>();
	private final Map<UUID, Long> frightAt = new HashMap<>(); // when each player's fright is due; MAX_VALUE once done

	MoonMoods(JavaPlugin plugin, Store store, Supplier<World> world) {
		this.plugin = plugin;
		this.store = store;
		this.world = world;
		worldGuard = Bukkit.getPluginManager().isPluginEnabled("WorldGuard");
		var y = store.yaml;
		y.addDefault("moods.enabled", true);
		for (Mood m : Mood.values()) {
			y.addDefault("moods." + m.id() + ".weight", m.weight);
			y.addDefault("moods." + m.id() + ".message", m.message);
			y.addDefault("moods." + m.id() + ".can_sleep", !m.bad);
		}
		y.addDefault("moods.lucky.extra_drop_chance", 0.25);
		y.addDefault("moods.payday.min", 2);
		y.addDefault("moods.payday.max", 6);
		y.addDefault("moods.payday.cap", 150);
		y.addDefault("moods.witching_hour.chance", 0.25);
		y.addDefault("moods.witching_hour.max_nearby", 5);
		y.addDefault("moods.all_eyes.eyes_multiplier", 40);
		y.addDefault("moods.all_eyes.herobrine_multiplier", 10);
		y.addDefault("moods.mutant.multiplier", 40);
		y.addDefault("moods.mutant.limit", 2);
		y.addDefault("moods.tax.amount", 5);
		Bukkit.getPluginManager().registerEvents(this, plugin);
	}

	Mood current() { return mood; }

	static List<String> ids() {
		List<String> ids = new ArrayList<>();
		for (Mood m : Mood.values()) ids.add(m.id());
		return ids;
	}

	// ---- start and end ----

	/** The face is up: roll tonight's mood, or carry on with it if it was already rolled. */
	void rise(long night) {
		if (mood != null || !store.yaml.getBoolean("moods.enabled")) return;
		if (store.yaml.getLong("state.mood_night", Long.MIN_VALUE) == night) {
			Mood tonight = Mood.of(store.yaml.getString("state.mood", ""));
			if (tonight != null) begin(tonight);
			return;
		}
		Mood last = Mood.of(store.yaml.getString("state.mood", ""));
		Map<Mood, Double> weights = new EnumMap<>(Mood.class);
		for (Mood m : Mood.values()) {
			if (m != last && whyNot(m) == null) weights.put(m, store.yaml.getDouble("moods." + m.id() + ".weight"));
		}
		start(pick(weights, ThreadLocalRandom.current().nextDouble()), night);
	}

	/** A new mood for tonight (null for none), with its message and one-time effects. */
	void start(Mood next, long night) {
		fall();
		lucky.clear();
		paid.clear();
		frightAt.clear();
		store.yaml.set("state.mood_night", night);
		store.yaml.set("state.mood", next == null ? "none" : next.id());
		store.save();
		if (next == null) return;
		String msg = store.yaml.getString("moods." + next.id() + ".message"); // no fallback here: it would hide the default
		if (msg != null && !msg.isBlank()) Bukkit.broadcast(Msg.legacy(msg));
		begin(next);
		if (next == Mood.TAX) tax();
	}

	private void begin(Mood next) {
		mood = next;
		var y = store.yaml;
		if (next == Mood.ALL_EYES) {
			boost("eyes", y.getDouble("moods.all_eyes.eyes_multiplier"), 4);
			boost("herobrine", y.getDouble("moods.all_eyes.herobrine_multiplier"), 1);
		} else if (next == Mood.MUTANT) {
			boost("bosses", y.getDouble("moods.mutant.multiplier"), y.getInt("moods.mutant.limit"));
		}
		if (!canSleep(next)) for (Player p : Bukkit.getOnlinePlayers()) {
			if (p.isSleeping() && p.getWorld().equals(world.get())) {
				p.wakeup(false);
				cantSleep(p);
			}
		}
		tick();
	}

	void fall() {
		if (mood == Mood.ALL_EYES || mood == Mood.MUTANT) clearBoosts();
		mood = null;
	}

	/** Picks by weight. roll is 0 to 1. Null if nothing has any weight. */
	static Mood pick(Map<Mood, Double> weights, double roll) {
		double total = 0;
		for (double w : weights.values()) total += Math.max(0, w);
		double left = roll * total;
		Mood last = null;
		for (var e : weights.entrySet()) {
			if (e.getValue() <= 0) continue;
			last = e.getKey();
			left -= e.getValue();
			if (left < 0) return last;
		}
		return last;
	}

	/** Why a mood can't happen right now, or null if it can. */
	String whyNot(Mood m) {
		return switch (m) {
			case PAYDAY -> Money.available() ? null : "there's no economy plugin";
			case TAX -> !Money.available() ? "there's no economy plugin"
				: Bukkit.getOnlinePlayers().size() < 2 ? "it needs at least 2 players online" : null;
			case ALL_EYES, MUTANT -> whispers() != null ? null : "it needs Whispers of the Void 1.2.0 or newer";
			default -> null;
		};
	}

	// ---- who it reaches ----

	private boolean underMoon(Player p) {
		return p.getWorld().equals(world.get()) && !p.hasMetadata("NPC")
			&& (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
	}

	/** For the bad moods: under the moon and not in a safe zone. */
	private boolean exposed(Player p) {
		return underMoon(p) && !(worldGuard && SafeZone.at(p.getLocation()));
	}

	// ---- Whispers of the Void, by reflection so it stays optional ----

	private static Plugin whispers() {
		Plugin w = Bukkit.getPluginManager().getPlugin("WhispersOfTheVoid");
		if (w == null || !w.isEnabled()) return null;
		try {
			w.getClass().getMethod("boost", String.class, double.class, int.class, Predicate.class);
			return w;
		} catch (NoSuchMethodException e) {
			return null; // older than 1.2.0
		}
	}

	private void boost(String creature, double multiplier, int limit) {
		Plugin w = whispers();
		if (w == null) return;
		Predicate<Player> who = this::exposed;
		try {
			w.getClass().getMethod("boost", String.class, double.class, int.class, Predicate.class)
				.invoke(w, creature, multiplier, limit, who);
		} catch (ReflectiveOperationException e) {
			plugin.getLogger().warning("Face Moon: couldn't boost " + creature + " (" + e + ")");
		}
	}

	private void clearBoosts() {
		Plugin w = whispers();
		if (w == null) return;
		try {
			w.getClass().getMethod("clearBoosts").invoke(w);
		} catch (ReflectiveOperationException e) {
			plugin.getLogger().warning("Face Moon: couldn't end the extra spawns (" + e + ")");
		}
	}

	// ---- every 5 seconds: Luck for whoever shows up, and frights ----

	void tick() {
		if (mood == Mood.LUCKY) {
			for (Player p : Bukkit.getOnlinePlayers()) {
				if (underMoon(p) && lucky.add(p.getUniqueId())) p.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, LUCK_TICKS, 0));
			}
		} else if (mood == Mood.FRIGHT) {
			long now = System.currentTimeMillis();
			for (Player p : Bukkit.getOnlinePlayers()) {
				if (!exposed(p)) continue;
				Long due = frightAt.computeIfAbsent(p.getUniqueId(), id -> now + ThreadLocalRandom.current().nextLong(20_000, 360_000));
				// Blinding someone in the air or on a ride could kill them: wait.
				if (now < due || p.isDead() || p.isGliding() || p.isInsideVehicle() || p.getFallDistance() > 2) continue;
				frightAt.put(p.getUniqueId(), Long.MAX_VALUE);
				fright(p);
			}
		}
	}

	private static void fright(Player p) {
		p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, SoundCategory.AMBIENT, 1f, 0.7f);
		p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 20 * 6, 0, false, false, false));
		p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 20 * 9, 0, false, false, false));
	}

	// ---- Moon Tax ----

	private void tax() {
		double amount = store.yaml.getDouble("moods.tax.amount");
		List<Player> payers = new ArrayList<>();
		for (Player p : Bukkit.getOnlinePlayers()) if (amount > 0 && Money.take(p, amount)) payers.add(p);
		if (payers.isEmpty()) return;
		double pot = amount * payers.size();
		Player winner = payers.get(ThreadLocalRandom.current().nextInt(payers.size()));
		payUnearned(winner, pot);
		for (Player p : payers) p.sendMessage(Component.text("The moon took " + Money.format(amount) + " from you. The moon thanks you.", NamedTextColor.GRAY));
		Bukkit.broadcast(Component.text("The moon gave the whole pot, " + Money.format(pot) + ", to " + winner.getName() + ". It won't say why.", NamedTextColor.YELLOW));
	}

	/** Moon money doesn't count as money earned in the Faction War. */
	private static void payUnearned(Player p, double amount) {
		Money.give(p, amount);
		WeeklyEvent.unearned(p, amount);
	}

	// ---- mobs and mining ----

	/** What Payday still pays: the roll, but never past the night's cap. */
	static double payout(double rolled, double paidTonight, double cap) {
		return Math.max(0, Math.min(rolled, cap - paidTonight));
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onDeath(EntityDeathEvent event) {
		if (mood == null) return;
		LivingEntity dead = event.getEntity();
		Player killer = dead.getKiller();
		// Spawner mobs don't count, so farms can't cash in.
		if (killer == null || !(dead instanceof Mob) || dead.fromMobSpawner() || !underMoon(killer)) return;
		var y = store.yaml;
		var random = ThreadLocalRandom.current();
		switch (mood) {
			case BIG_BRAIN -> event.setDroppedExp(event.getDroppedExp() * 2);
			case LUCKY -> {
				if (dead instanceof Enemy && random.nextDouble() < y.getDouble("moods.lucky.extra_drop_chance")) extraDrop(event);
			}
			case PAYDAY -> {
				if (!(dead instanceof Enemy)) return;
				double min = y.getDouble("moods.payday.min"), max = Math.max(min, y.getDouble("moods.payday.max"));
				double before = paid.getOrDefault(killer.getUniqueId(), 0.0);
				double pay = payout(Math.round(min + random.nextDouble() * (max - min)), before, y.getDouble("moods.payday.cap"));
				if (pay <= 0) return;
				paid.put(killer.getUniqueId(), before + pay);
				payUnearned(killer, pay);
				killer.sendActionBar(Component.text("+" + Money.format(pay) + " from the moon", NamedTextColor.GOLD));
			}
			case WITCHING_HOUR -> {
				if (!(dead instanceof Witch)) return;
				event.getDrops().add(new ItemStack(random.nextBoolean() ? Material.GLOWSTONE_DUST : Material.REDSTONE, random.nextInt(2, 6)));
				if (random.nextDouble() < 0.2) event.getDrops().add(new ItemStack(Material.EXPERIENCE_BOTTLE, random.nextInt(1, 4)));
			}
			default -> { }
		}
	}

	/** One more of something it dropped. Never gear, or items it was carrying (they may be a player's). */
	private static void extraDrop(EntityDeathEvent event) {
		Set<Material> carried = new HashSet<>();
		var gear = event.getEntity().getEquipment();
		if (gear != null) {
			carried.add(gear.getItemInMainHand().getType());
			carried.add(gear.getItemInOffHand().getType());
			for (ItemStack armor : gear.getArmorContents()) if (armor != null) carried.add(armor.getType());
		}
		List<ItemStack> plain = event.getDrops().stream()
			.filter(i -> i != null && !i.isEmpty() && i.getMaxStackSize() > 1 && !i.hasItemMeta() && !carried.contains(i.getType())).toList();
		if (!plain.isEmpty()) event.getDrops().add(new ItemStack(plain.get(ThreadLocalRandom.current().nextInt(plain.size())).getType()));
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onMine(BlockBreakEvent event) {
		if (mood == Mood.BIG_BRAIN && underMoon(event.getPlayer())) event.setExpToDrop(event.getExpToDrop() * 2);
	}

	/** Witching Hour: some monsters turn up as witches instead. */
	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onSpawn(CreatureSpawnEvent event) {
		if (mood != Mood.WITCHING_HOUR || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) return;
		Location at = event.getLocation();
		if (!at.getWorld().equals(world.get())) return;
		switch (event.getEntityType()) {
			case ZOMBIE, SKELETON, CREEPER, SPIDER -> { }
			default -> { return; }
		}
		if (ThreadLocalRandom.current().nextDouble() >= store.yaml.getDouble("moods.witching_hour.chance")) return;
		if (at.getNearbyEntitiesByType(Witch.class, 48).size() >= store.yaml.getInt("moods.witching_hour.max_nearby")) return;
		event.setCancelled(true);
		at.getWorld().spawn(at, Witch.class, CreatureSpawnEvent.SpawnReason.CUSTOM);
	}

	// ---- no sleeping through the bad ones ----

	private boolean canSleep(Mood m) { return store.yaml.getBoolean("moods." + m.id() + ".can_sleep", !m.bad); }

	private boolean keptAwake(Player p) { return mood != null && !canSleep(mood) && p.getWorld().equals(world.get()); }

	/** SleepMost's commands that count as sleeping without a bed: /sleep, /sm sleep and /sleepmost sleep. */
	static boolean isSleepCommand(String message) {
		String[] words = message.substring(1).trim().toLowerCase(Locale.ROOT).split("\\s+");
		String command = words[0].substring(words[0].indexOf(':') + 1);
		return command.equals("sleep") || (command.equals("sm") || command.equals("sleepmost")) && words.length > 1 && words[1].equals("sleep");
	}

	private static void cantSleep(Player p) {
		p.sendMessage(Msg.legacy("&8&oYou can't sleep. It's looking at you."));
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void onBed(PlayerBedEnterEvent event) {
		if (!keptAwake(event.getPlayer())) return;
		event.setCancelled(true);
		cantSleep(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
	public void onSleepCommand(PlayerCommandPreprocessEvent event) {
		if (!keptAwake(event.getPlayer()) || !isSleepCommand(event.getMessage())) return;
		event.setCancelled(true);
		cantSleep(event.getPlayer());
	}
}
