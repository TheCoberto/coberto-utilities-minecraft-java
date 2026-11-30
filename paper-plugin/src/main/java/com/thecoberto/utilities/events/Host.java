package com.thecoberto.utilities.events;

import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.ZoneId;

/** What the weekly systems need from {@link WeeklyEvent}: settings, Discord, chat, history, saving. */
interface Host {
	JavaPlugin plugin();

	/** A section of weekly-event.yml (never null). */
	ConfigurationSection settings(String path);

	ZoneId zone();

	/** Posts to the #events webhook (off the main thread). ping: mention the @Events role. */
	void discord(String title, String text, int color, boolean ping);

	/** A chat line to everyone, with the [Weekly Event] prefix. */
	void broadcast(Component message);

	/** Adds a line to the Event History (and refreshes the Discord board). */
	void history(String line);

	/** Saves weekly-event-data.yml. */
	void save();

	/** Locks or unlocks faction switching (LuckPerms factions.select). */
	void lockFactions(boolean lock);
}
