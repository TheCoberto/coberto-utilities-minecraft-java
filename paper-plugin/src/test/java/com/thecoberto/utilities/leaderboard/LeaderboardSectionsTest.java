package com.thecoberto.utilities.leaderboard;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LeaderboardSectionsTest {
	@Test
	void jobsShareOneSectionAndEmptyCategoriesAreLeftOut() {
		var a = new Leaderboard.Row(UUID.randomUUID(), "A_b", 5, new Leaderboard.Vanilla(0, 0, 0, 0, 0, 0), 0, 0, Map.of());
		var b = new Leaderboard.Row(UUID.randomUUID(), "B", 3, new Leaderboard.Vanilla(0, 0, 0, 0, 0, 0), 0, 0, Map.of());
		var cats = List.of(
				new Leaderboard.Category("richest", "💰 Richest", r -> 1, r -> "$1"),
				new Leaderboard.Category("kills", "⚔️ Player Kills", r -> 0, r -> "0"),
				new Leaderboard.Category("job-miner", "🛠️ Miner", r -> 1, r -> "Level 5"),
				new Leaderboard.Category("job-digger", "🛠️ Digger", r -> 1, r -> "Level 2"),
				new Leaderboard.Category("job-brewer", "🛠️ Brewer", r -> 0, r -> ""));

		assertEquals("\n\n## 💰 Richest\n🥇 **A\\_b** · $1\n\n🥈 **B** · $1"
				+ "\n\n## 🛠️ Best in each job\nMiner · **A\\_b** · Level 5\n\nDigger · **B** · Level 2",
				Leaderboard.sections(cats, Map.of("richest", List.of(a, b), "kills", List.of(),
						"job-miner", List.of(a, b), "job-digger", List.of(b), "job-brewer", List.of())));
	}
}
