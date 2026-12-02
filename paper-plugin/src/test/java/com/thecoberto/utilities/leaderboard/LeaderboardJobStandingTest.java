package com.thecoberto.utilities.leaderboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeaderboardJobStandingTest {
	@Test
	void anUntouchedLevelOneJobDoesNotRank() {
		assertEquals(0, new Leaderboard.JobStanding(1, 0, 100).rank());
	}

	@Test
	void experienceBreaksTiesWithinTheSameLevel() {
		var lessProgress = new Leaderboard.JobStanding(42, 25, 100);
		var moreProgress = new Leaderboard.JobStanding(42, 75, 100);

		assertTrue(moreProgress.rank() > lessProgress.rank());
	}

	@Test
	void levelAlwaysOutranksProgressInThePreviousLevel() {
		var almostLevelled = new Leaderboard.JobStanding(42, 99, 100);
		var nextLevel = new Leaderboard.JobStanding(43, 0, 100);

		assertTrue(nextLevel.rank() > almostLevelled.rank());
	}
}
