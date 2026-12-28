package com.thecoberto.utilities;

import com.thecoberto.utilities.blackmarket.BlackMarket;
import com.thecoberto.utilities.classes.Classes;
import com.thecoberto.utilities.kingdom.ClanArchive;
import com.thecoberto.utilities.kingdom.KingdomBoard;
import com.thecoberto.utilities.leaderboard.Leaderboard;
import com.thecoberto.utilities.market.MarketBoard;
import com.thecoberto.utilities.market.Spending;
import com.thecoberto.utilities.music.MusicSelector;
import com.thecoberto.utilities.prank.PrankButton;
import com.thecoberto.utilities.vip.VipSync;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Coberto's Utilities for Paper: Classes, Activity Rewards, Loot Crates, the
 * Music Selector and the Prank Button. Each feature lives in its own class.
 */
public final class CobertoUtilities extends JavaPlugin implements TabExecutor {
	private SpecialBlocks blocks;
	private ClanArchive clanArchive;
	private VipSync vipSync;

	@Override
	public void onEnable() {
		saveDefaultConfig();
		Money.hook();
		if (!Money.available()) getLogger().warning("No economy found through Vault. Activity Rewards and song prices won't work.");

		blocks = new SpecialBlocks(this);
		new Classes(this).enable();
		new ActivityRewards(this);
		new Crates(this, blocks);
		new MusicSelector(this, blocks);
		new PrankButton(this, blocks);
		new UnbreakableAnvil(this, blocks);
		new WorldCleanup(this);
		new Unload(this);
		new AreaTitles(this);
		new PlaceRefund(this);
		// Refuse placements in WorldGuard regions before they start. Checked here so the class
		// (which uses WorldGuard's API) is never loaded without WorldGuard.
		if (getServer().getPluginManager().isPluginEnabled("WorldGuard")) new RegionPlaceGuard(this);
		// The same for GriefPrevention claims, with a "This land is claimed by ..." message.
		ClaimPlaceGuard.start(this);
		new MenuSortGuard(this);
		new Lumberjack(this);
		new Snowfall(this); // /snowfall on|off: winter in the temperate biomes (datapack + restart), no ice, then a Thaw
		new LiveNotice(this); // "Crobus is live" in chat when the Twitch stream starts, then every 10 minutes
		new ChatToggle(this); // /chattoggle (/deafen): hide other players' chat from yourself
		new BedrockMenu(this); // the compass menu: a form on Bedrock (needs Floodgate), a chest menu on Java
		if (getServer().getPluginManager().isPluginEnabled("Essentials")) new NameHome(this); // /namehome: Set Home Here, with a typed name
		clanArchive = new ClanArchive(this); // a copy of every clan, so deleted ones can be restored
		new KingdomBoard(this, clanArchive); // factions and clans on Discord, through a webhook
		new Spending(this); // who pays for drinks and songs, and how much (Market Board feed + /spending)
		new MarketBoard(this); // the shop on Discord: board, trade feed, New in the Shop
		new Leaderboard(this); // top players on Discord: money, kills, claims, playtime...
		new BlackMarket(this); // the shady dealer who moves to a new spot every night
		new FaceMoon(this); // some nights the moon is TheCoberto's face (a pack sent to Java players)
		new com.thecoberto.utilities.events.WeeklyEvent(this, blocks); // a different event every week, plus the Faction Battle
		if (getServer().getPluginManager().isPluginEnabled("DiscordSRV")
				&& getServer().getPluginManager().isPluginEnabled("LuckPerms")) {
			vipSync = new VipSync(this);
		} else {
			getCommand("vipsync").setExecutor((sender, command, label, args) -> {
				Msg.error(sender, "VIP sync requires DiscordSRV and LuckPerms.");
				return true;
			});
		}

		getCommand("utilitiesgive").setExecutor(this);
		getCommand("utilitiesgive").setTabCompleter(this);
		getCommand("utilitiesplace").setExecutor(this);
		getCommand("utilitiesplace").setTabCompleter(this);
	}

	@Override
	public void onDisable() {
		if (vipSync != null) vipSync.close();
		// Utilities stops before SimpleClans (it soft-depends on it), so this is the last look at the clans.
		if (clanArchive != null) clanArchive.snapshot();
		Spending.saveNow();
	}

	/** /utilitiesgive <block> [player] [amount] */
	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (command.getName().equals("utilitiesplace")) return place(sender, args);
		if (args.length < 1 || args.length > 3) return false;
		SpecialBlocks.Kind kind = blocks.kinds().get(args[0].toLowerCase(Locale.ROOT));
		if (kind == null) {
			Msg.error(sender, "Choose one of: " + String.join(", ", blocks.kinds().keySet()));
			return true;
		}
		Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : sender instanceof Player p ? p : null;
		if (target == null) {
			Msg.error(sender, args.length >= 2 ? "No player called " + args[1] + " is online." : "Say who to give it to.");
			return true;
		}
		Integer amount = args.length == 3 ? Msg.parseInt(args[2], 1, 64) : Integer.valueOf(1);
		if (amount == null) return false;
		ItemStack item = blocks.item(kind, amount);
		target.getInventory().addItem(item).values().forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
		sender.sendMessage(Component.text("Gave " + amount + " " + kind.name() + " to " + target.getName() + "."));
		return true;
	}

	/** /utilitiesplace <block> <world> <x> <y> <z>: place one from the console. */
	private boolean place(CommandSender sender, String[] args) {
		if (args.length != 5) return false;
		SpecialBlocks.Kind kind = blocks.kinds().get(args[0].toLowerCase(Locale.ROOT));
		if (kind == null) {
			Msg.error(sender, "Choose one of: " + String.join(", ", blocks.kinds().keySet()));
			return true;
		}
		org.bukkit.World world = Bukkit.getWorld(args[1]);
		Integer x = Msg.parseInt(args[2], -30_000_000, 30_000_000), y = Msg.parseInt(args[3], -2048, 2048), z = Msg.parseInt(args[4], -30_000_000, 30_000_000);
		if (world == null || x == null || y == null || z == null) {
			Msg.error(sender, "Usage: /utilitiesplace <block> <world> <x> <y> <z>");
			return true;
		}
		blocks.placeAt(kind, world.getBlockAt(x, y, z));
		sender.sendMessage(Component.text("Placed a " + kind.name() + " at " + world.getName() + " " + x + " " + y + " " + z + "."));
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (args.length == 1) return Msg.matching(new ArrayList<>(blocks.kinds().keySet()), args[0]);
		if (args.length == 2 && command.getName().equals("utilitiesplace")) return Msg.matching(Bukkit.getWorlds().stream().map(org.bukkit.World::getName).toList(), args[1]);
		if (args.length == 2) return null; // online player names
		return List.of();
	}
}
