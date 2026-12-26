package com.thecoberto.utilities.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class HourEventTest {
	private static final long NOW = 1_800_000_000L;

	@Test
	void tournamentIncludesRacesAndDoesNotRepeatAcrossReloads() {
		TestHost host = new TestHost(List.of("Sumo"), List.of("Elytra Rings"));
		HourEvent event = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		event.load(saved("sumo", NOW - 10_000));
		event.tick(NOW);

		MemoryConfiguration next = save(event);
		assertEquals("Elytra Rings", next.getString("game"));
		assertTrue(next.getBoolean("timed-game"));
		assertTrue(event.howToPlay().contains("fastest time"));

		HourEvent reloaded = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		reloaded.load(next);
		assertTrue(reloaded.howToPlay().contains("fastest time"));
		next.set("start", NOW - 10_000);
		reloaded.load(next);
		reloaded.tick(NOW);
		assertEquals("Sumo", save(reloaded).getString("game"));
		assertFalse(save(reloaded).getBoolean("timed-game"));
	}

	@Test
	void raceNightUsesOnlyRacesAndExcludesPreviousEvenWithDuplicates() {
		TestHost host = new TestHost(List.of("Sumo"), List.of("Elytra Rings", "elytra rings", "Parkour Race"));
		HourEvent event = new HourEvent(HourEvent.Kind.RACE, "race-night", host);
		event.load(saved("Elytra Rings", NOW - 10_000));
		event.tick(NOW);
		assertEquals("Parkour Race", save(event).getString("game"));
		assertTrue(save(event).getBoolean("timed-game"));
	}

	@Test
	void repairsUnannouncedLegacyRepeatWithoutChangingItsDate() {
		TestHost host = new TestHost(List.of("Sumo", "Boxing"), List.of());
		HourEvent event = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		MemoryConfiguration previous = saved("Sumo", NOW + 1000);
		event.load(previous);
		assertTrue(event.repairLegacySchedule(previous, List.of(
				"**Dec 3** · 🏁 Race Night: Sumo: nobody scored",
				"**Dec 2** · 🏆 Sumo Tournament: nobody scored"), NOW));
		MemoryConfiguration repaired = save(event);
		assertEquals("Boxing", repaired.getString("game"));
		assertEquals(NOW + 1000, repaired.getLong("start"));
	}

	@Test
	void repairsRepeatedLegacyRace() {
		TestHost host = new TestHost(List.of("Sumo"), List.of("Elytra Rings", "Parkour Race"));
		HourEvent event = new HourEvent(HourEvent.Kind.RACE, "race-night", host);
		MemoryConfiguration previous = saved("Elytra Rings", NOW + 1000);
		event.load(previous);
		assertTrue(event.repairLegacySchedule(previous,
				List.of("**Dec 2** · 🏁 Race Night: Elytra Rings: nobody scored"), NOW));
		assertEquals("Parkour Race", save(event).getString("game"));
		assertTrue(save(event).getBoolean("timed-game"));
	}

	@Test
	void leavesAnnouncedAndNonRepeatedLegacySchedulesAlone() {
		TestHost host = new TestHost(List.of("Sumo", "Boxing"), List.of());
		HourEvent event = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		MemoryConfiguration previous = saved("Sumo", NOW + 1000);
		previous.set("announced", true);
		event.load(previous);
		assertFalse(event.repairLegacySchedule(previous, List.of("**Dec 2** · 🏆 Sumo Tournament: nobody scored"), NOW));
		previous.set("announced", false);
		event.load(previous);
		assertFalse(event.repairLegacySchedule(previous, List.of("**Dec 2** · 🏆 Boxing Tournament: nobody scored"), NOW));
		assertEquals("Sumo", save(event).getString("game"));
	}

	@Test
	void tournamentRaceKeepsOnlyTheBestTimeForTheSelectedGame() {
		TestHost host = new TestHost(List.of("Sumo"), List.of("Elytra Rings", "Parkour Race"));
		HourEvent event = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		MemoryConfiguration state = saved("Elytra Rings", NOW);
		state.set("running", true);
		state.set("timed-game", true);
		event.load(state);

		event.time("Alex", 30, "elytra rings");
		event.time("Alex", 40, "Elytra Rings");
		event.time("Alex", 25, "Elytra Rings");
		event.time("Alex", 10, "Parkour Race");
		event.win("Alex", "Elytra Rings");

		assertEquals(List.of("25.0\tAlex"), save(event).getStringList("scores"));
	}

	@Test
	void ordinaryTournamentCountsMatchingWinsButNotRaceTimes() {
		TestHost host = new TestHost(List.of("PvP Arena"), List.of("Elytra Rings"));
		HourEvent event = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", host);
		MemoryConfiguration state = saved("PvP Arena", NOW);
		state.set("running", true);
		event.load(state);

		event.win("Alex", "the PvP Arena");
		event.win("Alex", "PVP ARENA");
		event.win("Alex", "Sumo");
		event.time("Alex", 10, "Elytra Rings");

		assertEquals(List.of("2.0\tAlex"), save(event).getStringList("scores"));
	}

	private static MemoryConfiguration saved(String game, long start) {
		MemoryConfiguration data = new MemoryConfiguration();
		data.set("game", game);
		data.set("start", start);
		return data;
	}

	private static MemoryConfiguration save(HourEvent event) {
		MemoryConfiguration data = new MemoryConfiguration();
		event.save(data);
		return data;
	}

	private static final class TestHost implements Host {
		private final MemoryConfiguration settings = new MemoryConfiguration();

		TestHost(List<String> games, List<String> races) {
			settings.set("tournament.games", games);
			settings.set("race-night.games", races);
		}

		@Override public JavaPlugin plugin() { return null; }
		@Override public ConfigurationSection settings(String path) { return settings.getConfigurationSection(path); }
		@Override public ZoneId zone() { return ZoneId.of("America/New_York"); }
		@Override public Player onlinePlayer(String name) { return null; }
		@Override public void discord(String title, String text, int color, boolean ping) {}
		@Override public void update(String title, String text, int color, boolean ping) {}
		@Override public void fanfare(String title, TextColor color, String subtitle, String sound) {}
		@Override public void broadcast(Component message) {}
		@Override public void history(String line) {}
		@Override public void champion(String player, String event) {}
		@Override public WarStats records() { return new WarStats(); }
		@Override public void saveRecords() {}
		@Override public void save() {}
		@Override public void lockFactions(boolean lock) {}
	}
}
