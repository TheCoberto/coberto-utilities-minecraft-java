package com.thecoberto.utilities.events;

import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.ZoneId;

/** What the weekly systems need from {@link WeeklyEvent}: settings, Discord, chat, history, saving. */
interface Host {
	JavaPlugin plugin();

	/** A section of weekly-event.yml (never null). */
	ConfigurationSection settings(String path);

	ZoneId zone();

	Player onlinePlayer(String name);

	/** Posts to the #events webhook (off the main thread). ping: mention the @Events role. */
	void discord(String title, String text, int color, boolean ping);

	/**
	 * Posts to the Event Updates thread in #events (updates-thread-id, set with /weeklyevent thread;
	 * the channel itself if none is set): announcements, reminders, results, standings, crate drops.
	 * The channel itself only holds the Event History board, so the schedule never scrolls away.
	 */
	void update(String title, String text, int color, boolean ping);

	/** An on-screen title and a sound for everyone online (sound: a key like "event.raid.horn"). */
	void fanfare(String title, net.kyori.adventure.text.format.TextColor color, String subtitle, String sound);

	/** A chat line to everyone, with the [Weekly Event] prefix. */
	void broadcast(Component message);

	/** Adds a line to the Event History (and refreshes the Discord board). */
	void history(String line);

	/** An event winner joins the Winner's Club and the Hall of Fame: runs hall-of-fame.command from the console. */
	void champion(String player, String event);

	/** The all-time Faction War records (faction-war-stats.yml). */
	WarStats records();

	/** Saves faction-war-stats.yml. */
	void saveRecords();

	/** Saves weekly-event-data.yml. */
	void save();

	/** Locks or unlocks faction switching (LuckPerms factions.select). */
	void lockFactions(boolean lock);
}
