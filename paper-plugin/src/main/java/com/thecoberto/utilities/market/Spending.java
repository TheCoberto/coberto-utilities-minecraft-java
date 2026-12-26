package com.thecoberto.utilities.market;

import com.thecoberto.utilities.Money;
import com.thecoberto.utilities.Msg;
import com.thecoberto.utilities.music.WorldGuardArea;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Money players pay into the server's own attractions: drinks (Beverages machines and the
 * bartender's Beverage Stand menu), songs (Music Selectors), and casino games. Who paid, for what,
 * where, and the totals, all time and today. Saved in spending-data.yml. The Market Board shows
 * today's totals and puts purchases and notable wins in its Transactions feed.
 * <ul>
 *   <li>Music Selectors call {@link #record} directly.</li>
 *   <li>Beverages machines fire Beverages' BeveragePurchaseEvent (1.3.0+), picked up here without
 *       compiling against Beverages.</li>
 *   <li>Menus (DeluxeMenus) and Blackjack run {@code /spendlog} from the console.</li>
 * </ul>
 * {@code /spending [today|player <name>]} shows it (cobertoutilities.admin). Main thread only.
 */
public final class Spending implements TabExecutor, Listener {
	public static final String DRINKS = "drinks", MUSIC = "music", SLOTS = "slots",
			BLACKJACK = "blackjack", OTHER = "other";

	/** One purchase or bet. place may be null (no named area); won is money paid back. */
	public record Purchase(String player, String kind, String item, String place, double price, double won) {
		public Purchase(String player, String kind, String item, String place, double price) {
			this(player, kind, item, place, price, 0);
		}
	}

	/** A count of purchases or bets, the money spent, and the total paid back. */
	static final class Tally {
		long count;
		double money, won;

		void add(Purchase p) {
			count++;
			money += p.price();
			won += p.won();
		}
	}

	/** Totals for a span of time (all time, or one day). */
	static final class Ledger {
		final Tally total = new Tally();
		final Map<String, Tally> kinds = new HashMap<>(), players = new HashMap<>(), items = new HashMap<>(),
				places = new HashMap<>();

		void add(Purchase p) {
			total.add(p);
			kinds.computeIfAbsent(p.kind(), k -> new Tally()).add(p);
			players.computeIfAbsent(p.player(), k -> new Tally()).add(p);
			items.computeIfAbsent(label(p.kind()) + " " + p.item(), k -> new Tally()).add(p);
			places.computeIfAbsent(p.place() == null ? "Unnamed spot" : p.place(), k -> new Tally()).add(p);
		}

		Tally kind(String kind) {
			return kinds.getOrDefault(kind, new Tally());
		}

		void save(ConfigurationSection to) {
			to.set("count", total.count);
			to.set("money", total.money);
			to.set("won", total.won);
			// Lists, not sections: Bedrock names start with "." which YAML paths can't hold.
			to.set("kinds", write(kinds));
			to.set("players", write(players));
			to.set("items", write(items));
			to.set("places", write(places));
		}

		void load(ConfigurationSection from) {
			if (from == null) return;
			total.count = from.getLong("count");
			total.money = from.getDouble("money");
			total.won = from.getDouble("won");
			read(from.getStringList("kinds"), kinds);
			read(from.getStringList("players"), players);
			read(from.getStringList("items"), items);
			read(from.getStringList("places"), places);
		}
	}

	private static Spending instance;

	private final JavaPlugin plugin;
	private final File file;
	private final Ledger allTime = new Ledger();
	private Ledger today = new Ledger();
	private String day = LocalDate.now().toString();
	private final List<Consumer<Purchase>> listeners = new ArrayList<>();
	private boolean dirty;

	public Spending(JavaPlugin plugin) {
		this.plugin = plugin;
		instance = this;
		file = new File(plugin.getDataFolder(), "spending-data.yml");
		YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
		allTime.load(y.getConfigurationSection("all-time"));
		day = y.getString("today.day", day);
		today.load(y.getConfigurationSection("today"));
		roll();
		plugin.getCommand("spending").setExecutor(this);
		plugin.getCommand("spending").setTabCompleter(this);
		plugin.getCommand("spendlog").setExecutor(this);
		hookBeverages();
		hookSlots();
		// Slots can spin many times a minute: save at most every 30 seconds (and on shutdown).
		Bukkit.getScheduler().runTaskTimer(plugin, () -> {
			if (dirty) save();
		}, 600L, 600L);
	}

	/** On shutdown. */
	public static void saveNow() {
		if (instance != null && instance.dirty) instance.save();
	}

	/** Null until the plugin has started. */
	public static Spending get() {
		return instance;
	}

	/** Called with every purchase (the Market Board feed, the Faction War). */
	public void onPurchase(Consumer<Purchase> listener) {
		listeners.add(listener);
	}

	/** Records a money purchase at a named place (null: no name). */
	public static void record(Player player, String kind, String item, String place, double price) {
		record(player, kind, item, place, price, 0);
	}

	/** Records a bet and the amount paid back, if any. */
	public static void record(Player player, String kind, String item, String place, double price, double won) {
		record(player.getName(), kind, item, place, price, won);
	}

	/** Records a money purchase. Free things (price 0) aren't recorded. */
	public static void record(Player player, String kind, String item, Location where, double price) {
		record(player, kind, item, where, price, 0);
	}

	/** Records a bet and the amount paid back, if any. */
	public static void record(Player player, String kind, String item, Location where, double price, double won) {
		record(player.getName(), kind, item, placeOf(where), price, won);
	}

	private static void record(String player, String kind, String item, String place, double price, double won) {
		if (instance == null || price <= 0) return;
		instance.add(new Purchase(player, kind, item, place, price, won));
	}

	private void add(Purchase p) {
		roll();
		allTime.add(p);
		today.add(p);
		dirty = true;
		for (Consumer<Purchase> l : listeners) {
			try {
				l.accept(p);
			} catch (RuntimeException e) {
				plugin.getLogger().warning("Spending: a listener failed: " + e);
			}
		}
	}

	/** Today's totals. */
	Ledger today() {
		roll();
		return today;
	}

	private void roll() {
		String now = LocalDate.now().toString();
		if (now.equals(day)) return;
		day = now;
		today = new Ledger();
	}

	private void save() {
		dirty = false;
		YamlConfiguration y = new YamlConfiguration();
		allTime.save(y.createSection("all-time"));
		ConfigurationSection t = y.createSection("today");
		today.save(t);
		t.set("day", day);
		try {
			y.save(file);
		} catch (IOException e) {
			plugin.getLogger().warning("Spending: couldn't save spending-data.yml: " + e);
		}
	}

	/** The WorldGuard area's greeting title (Market District, VIP Lounge...), else the world's name. */
	static String placeOf(Location where) {
		if (where == null || where.getWorld() == null) return null;
		if (Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
			try {
				String area = WorldGuardArea.at(where.clone().add(0.5, 0.5, 0.5));
				if (area != null) return area;
			} catch (RuntimeException | LinkageError ignored) {
				// WorldGuard changed under us: use the world's name.
			}
		}
		return where.getWorld().getName();
	}

	static String label(String kind) {
		return switch (kind) {
			case DRINKS -> "🍺";
			case SLOTS -> "🎰";
			case BLACKJACK -> "🃏";
			case MUSIC -> "🎵";
			default -> "🪙";
		};
	}

	// ---------------------------------------------------------------- Beverages

	/**
	 * Listens to Beverages' BeveragePurchaseEvent by name, so this plugin doesn't need Beverages
	 * to build or load. Beverages before 1.3.0 doesn't have the event: then nothing is hooked.
	 */
	private void hookBeverages() {
		Plugin beverages = Bukkit.getPluginManager().getPlugin("Beverages");
		if (beverages == null || !beverages.isEnabled()) return;
		try {
			Class<? extends Event> type = Class.forName("com.thecoberto.beverages.BeveragePurchaseEvent", true,
					beverages.getClass().getClassLoader()).asSubclass(Event.class);
			Method player = type.getMethod("getPlayer"), drink = type.getMethod("getDrink"),
					location = type.getMethod("getLocation"), currency = type.getMethod("getCurrency"),
					price = type.getMethod("getPrice");
			Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (listener, event) -> {
				if (!type.isInstance(event)) return;
				try {
					if (!"money".equals(currency.invoke(event))) return;
					record((Player) player.invoke(event), DRINKS, (String) drink.invoke(event),
							(Location) location.invoke(event), ((Number) price.invoke(event)).doubleValue());
				} catch (ReflectiveOperationException e) {
					plugin.getLogger().warning("Spending: couldn't read a Beverages purchase: " + e);
				}
			}, plugin);
			plugin.getLogger().info("Spending: tracking Beverages machine purchases.");
		} catch (ClassNotFoundException e) {
			plugin.getLogger().info("Spending: Beverages is older than 1.3.0, so its machines aren't tracked.");
		} catch (ReflectiveOperationException | ClassCastException e) {
			plugin.getLogger().warning("Spending: couldn't hook Beverages: " + e);
		}
	}

	/**
	 * Mystical Slots' SlotSpinEvent (SlotMachine 1.7.0+), by name like Beverages. The item is the
	 * outcome (Loss, Pair, Three of a kind, JACKPOT), so best sellers show how spins went.
	 */
	private void hookSlots() {
		Plugin slots = Bukkit.getPluginManager().getPlugin("SlotMachine");
		if (slots == null || !slots.isEnabled()) return;
		try {
			Class<? extends Event> type = Class.forName("com.thecoberto.slotmachine.SlotSpinEvent", true,
					slots.getClass().getClassLoader()).asSubclass(Event.class);
			Method player = type.getMethod("getPlayer"), location = type.getMethod("getLocation"),
					bet = type.getMethod("getBet"), won = type.getMethod("getWon"), outcome = type.getMethod("getOutcome");
			Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (listener, event) -> {
				if (!type.isInstance(event) || instance == null) return;
				try {
					double paid = ((Number) bet.invoke(event)).doubleValue();
					if (paid <= 0) return;
					String result = switch (String.valueOf(outcome.invoke(event))) {
						case "JACKPOT" -> "JACKPOT";
						case "TRIPLE" -> "Three of a kind";
						case "PAIR" -> "Pair";
						default -> "Loss";
					};
					Player p = (Player) player.invoke(event);
					add(new Purchase(p.getName(), SLOTS, result, placeOf((Location) location.invoke(event)), paid,
							((Number) won.invoke(event)).doubleValue()));
				} catch (ReflectiveOperationException e) {
					plugin.getLogger().warning("Spending: couldn't read a slots spin: " + e);
				}
			}, plugin);
			plugin.getLogger().info("Spending: tracking Mystical Slots spins.");
		} catch (ClassNotFoundException e) {
			plugin.getLogger().info("Spending: SlotMachine is older than 1.7.0, so slots aren't tracked.");
		} catch (ReflectiveOperationException | ClassCastException e) {
			plugin.getLogger().warning("Spending: couldn't hook SlotMachine: " + e);
		}
	}

	// ---------------------------------------------------------------- commands

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (command.getName().equalsIgnoreCase("spendlog")) return spendlog(sender, args);
		if (args.length >= 1 && args[0].equalsIgnoreCase("today")) {
			show(sender, "Spending today", today());
		} else if (args.length >= 2 && args[0].equalsIgnoreCase("player")) {
			showPlayer(sender, args[1]);
		} else {
			show(sender, "Spending, all time", allTime);
			sender.sendMessage(Component.text("/spending today · /spending player <name>", NamedTextColor.DARK_GRAY));
		}
		return true;
	}

	/** /spendlog <player> <drinks|music|other> <price> <item...>, or blackjack <bet> <won> <result>. */
	private boolean spendlog(CommandSender sender, String[] args) {
		if (args.length < 4) {
			Msg.error(sender, "Usage: /spendlog <player> <drinks|music|other> <price> <item...> | "
					+ "/spendlog <player> blackjack <bet> <won> <result>");
			return true;
		}
		Player player = Bukkit.getPlayerExact(args[0]);
		String kind = args[1].toLowerCase(Locale.ROOT);
		if (!kind.equals(DRINKS) && !kind.equals(MUSIC) && !kind.equals(BLACKJACK)) kind = OTHER;
		if (kind.equals(BLACKJACK) && args.length < 5) {
			Msg.error(sender, "Usage: /spendlog <player> blackjack <bet> <won> <result>");
			return true;
		}
		double price;
		try {
			price = Double.parseDouble(args[2].replace(",", "").replace("$", ""));
		} catch (NumberFormatException e) {
			Msg.error(sender, args[2] + " isn't a price.");
			return true;
		}
		double won = 0;
		int itemStart = 3;
		if (kind.equals(BLACKJACK)) {
			try {
				won = Double.parseDouble(args[3].replace(",", "").replace("$", ""));
			} catch (NumberFormatException e) {
				Msg.error(sender, args[3] + " isn't a payout.");
				return true;
			}
			if (won < 0) {
				Msg.error(sender, "A payout can't be negative.");
				return true;
			}
			itemStart = 4;
		}
		String item = String.join(" ", List.of(args).subList(itemStart, args.length));
		if (kind.equals(BLACKJACK)) {
			record(args[0], kind, item, player == null ? null : placeOf(player.getLocation()), price, won);
		} else if (player == null) {
			Msg.error(sender, args[0] + " isn't online.");
		} else {
			record(player, kind, item, player.getLocation(), price, won);
		}
		return true;
	}

	private void show(CommandSender sender, String title, Ledger l) {
		sender.sendMessage(Component.text(title + ": ", NamedTextColor.GOLD)
				.append(Component.text(Money.format(l.total.money) + " from " + Msg.plural(l.total.count, "purchase"),
						NamedTextColor.GREEN)));
		for (String kind : List.of(DRINKS, MUSIC, SLOTS, BLACKJACK, OTHER)) {
			Tally t = l.kinds.get(kind);
			if (t != null) line(sender, label(kind) + " " + capital(kind), t);
		}
		list(sender, "Top spenders", l.players);
		list(sender, "Best sellers", l.items);
		list(sender, "Places", l.places);
	}

	private void showPlayer(CommandSender sender, String name) {
		Tally all = find(allTime.players, name), now = find(today().players, name);
		if (all == null) {
			sender.sendMessage(Component.text(name + " hasn't paid for any server attractions yet.", NamedTextColor.GRAY));
			return;
		}
		line(sender, name + ", all time", all);
		line(sender, name + ", today", now == null ? new Tally() : now);
	}

	private static Tally find(Map<String, Tally> map, String name) {
		for (Map.Entry<String, Tally> e : map.entrySet()) if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
		return null;
	}

	private static void list(CommandSender sender, String title, Map<String, Tally> map) {
		if (map.isEmpty()) return;
		sender.sendMessage(Component.text(title + ":", NamedTextColor.YELLOW));
		int rank = 1;
		for (Map.Entry<String, Tally> e : top(map, 5)) line(sender, " " + rank++ + ". " + e.getKey(), e.getValue());
	}

	private static void line(CommandSender sender, String name, Tally t) {
		sender.sendMessage(Component.text(name + " ", NamedTextColor.WHITE)
				.append(Component.text(Money.format(t.money) + " (" + t.count + "×)"
						+ (t.won > 0 ? ", won back " + Money.format(t.won) : ""), NamedTextColor.GRAY)));
	}

	static List<Map.Entry<String, Tally>> top(Map<String, Tally> map, int n) {
		List<Map.Entry<String, Tally>> list = new ArrayList<>(map.entrySet());
		list.sort(Comparator.comparingDouble((Map.Entry<String, Tally> e) -> e.getValue().money).reversed()
				.thenComparing(Map.Entry::getKey));
		return list.subList(0, Math.min(n, list.size()));
	}

	private static String capital(String s) {
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (command.getName().equalsIgnoreCase("spendlog")) {
			if (args.length == 2) return Msg.matching(List.of(DRINKS, MUSIC, BLACKJACK, OTHER), args[1]);
			return null;
		}
		if (args.length == 1) return Msg.matching(List.of("today", "player"), args[0]);
		if (args.length == 2 && args[0].equalsIgnoreCase("player")) {
			return Msg.matching(new ArrayList<>(allTime.players.keySet()), args[1]);
		}
		return List.of();
	}

	// ---------------------------------------------------------------- saving helpers

	private static List<String> write(Map<String, Tally> map) {
		List<String> out = new ArrayList<>();
		// count, money, won, name (name last: it may hold anything but a tab)
		map.forEach((name, t) -> out.add(t.count + "\t" + t.money + "\t" + t.won + "\t" + name));
		return out;
	}

	private static void read(List<String> lines, Map<String, Tally> into) {
		for (String line : lines) {
			String[] p = line.split("\t", 4);
			if (p.length < 4) continue;
			try {
				Tally t = new Tally();
				t.count = Long.parseLong(p[0]);
				t.money = Double.parseDouble(p[1]);
				t.won = Double.parseDouble(p[2]);
				into.put(p[3], t);
			} catch (NumberFormatException ignored) {
			}
		}
	}
}
