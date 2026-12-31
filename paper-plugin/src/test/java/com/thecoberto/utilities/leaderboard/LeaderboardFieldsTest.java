package com.thecoberto.utilities.leaderboard;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LeaderboardFieldsTest {
	@Test
	void jobsShareOneFieldAndEmptyCategoriesAreLeftOut() {
		var a = new Leaderboard.Row(UUID.randomUUID(), "A_b", 5, new Leaderboard.Vanilla(0, 0, 0, 0, 0, 0), 0, 0, Map.of());
		var b = new Leaderboard.Row(UUID.randomUUID(), "B", 3, new Leaderboard.Vanilla(0, 0, 0, 0, 0, 0), 0, 0, Map.of());
		var cats = List.of(
				new Leaderboard.Category("richest", "💰 Richest", r -> 1, r -> "$1"),
				new Leaderboard.Category("kills", "⚔️ Player Kills", r -> 0, r -> "0"),
				new Leaderboard.Category("job-miner", "🛠️ Miner", r -> 1, r -> "Level 5"),
				new Leaderboard.Category("job-digger", "🛠️ Digger", r -> 1, r -> "Level 2"),
				new Leaderboard.Category("job-brewer", "🛠️ Brewer", r -> 0, r -> ""));

		var fields = Leaderboard.fields(cats, Map.of("richest", List.of(a, b), "kills", List.of(),
				"job-miner", List.of(a, b), "job-digger", List.of(b), "job-brewer", List.of()));

		assertEquals(2, fields.size());
		assertEquals("🥇 **A\\_b** · $1\n\n🥈 **B** · $1\n\u200b", fields.get(0).get("value"));
		assertEquals("🛠️ Best in each job", fields.get(1).get("name"));
		assertEquals("Miner · **A\\_b** · Level 5\n\nDigger · **B** · Level 2\n\u200b", fields.get(1).get("value"));
	}
}
