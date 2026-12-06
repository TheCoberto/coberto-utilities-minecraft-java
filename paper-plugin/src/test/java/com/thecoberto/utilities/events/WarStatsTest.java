package com.thecoberto.utilities.events;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WarStatsTest {
	private static WarStats oneWar() {
		WarStats s = new WarStats();
		s.warWon("crimson");
		s.played("DrCrobus", new double[] {0, 7000, 12, 200}, true, true);
		s.played(".kin6872", new double[] {0, 22000, 0, 129}, false, true);
		s.paid("DrCrobus", 3500);
		s.star("DrCrobus");
		return s;
	}

	@Test
	void countsWarsWonPerFactionAndPlayer() {
		WarStats s = oneWar();
		s.warWon("crimson");
		s.played("DrCrobus", new double[] {2, 100, 0, 0}, true, true);

		assertEquals(2, s.wars());
		assertEquals(2, s.wins("crimson"));
		assertEquals(0, s.wins("azure"));
		assertEquals("crimson", s.factionsByWins().get(0));
		assertEquals(2, s.totals("drcrobus").wins);
		assertEquals(2, s.totals("DrCrobus").wars);
		assertEquals(0, s.totals(".kin6872").wins);
		assertEquals(List.of("DrCrobus"), s.mostWins(5).stream().map(e -> e.getKey()).toList());
	}

	@Test
	void ranksAllTimeLeadersAndSkipsZeroes() {
		WarStats s = oneWar();

		assertEquals(".kin6872", s.leaders(1, 3).get(0).getKey());
		assertEquals("DrCrobus", s.leaders(3, 3).get(0).getKey());
		assertTrue(s.leaders(0, 3).isEmpty());
		assertEquals("12s", WarStats.time(12));
	}

	@Test
	void aSecondRowInOneWarIsNotASecondWar() {
		WarStats s = oneWar();
		s.played("DrCrobus", new double[] {1, 0, 0, 0}, false, false);

		assertEquals(1, s.totals("DrCrobus").wars);
		assertEquals(1, s.totals("DrCrobus").score[0], 0.001);
	}

	@Test
	void receiptsWaitUntilTaken() {
		WarStats s = new WarStats();
		s.owe(".Kin6872", "You were paid $500.");

		assertEquals(List.of("You were paid $500."), s.takeReceipts(".kin6872"));
		assertTrue(s.takeReceipts(".kin6872").isEmpty());
	}

	@Test
	void survivesSavingAndLoading(@TempDir File dir) throws IOException {
		File file = new File(dir, "faction-war-stats.yml");
		WarStats s = oneWar();
		s.owe(".kin6872", "You were paid $500.");
		s.save(file);

		WarStats loaded = new WarStats();
		loaded.load(file);

		assertEquals(1, loaded.wars());
		assertEquals(1, loaded.wins("crimson"));
		assertEquals(22000, loaded.totals(".kin6872").score[1], 0.001);
		assertEquals(3500, loaded.totals("DrCrobus").prize, 0.001);
		assertEquals(1, loaded.totals("DrCrobus").stars);
		assertEquals(List.of("You were paid $500."), loaded.takeReceipts(".kin6872"));
		assertNull(loaded.totals("Nobody"));
	}
}
