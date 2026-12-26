package com.thecoberto.utilities.events;

import com.thecoberto.utilities.events.TournamentGames.Mode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class TournamentGamesTest {
	private static final List<String> RACES = List.of("Ice Boat Racing", "Parkour Race");

	@Test
	void picksTheScoringForEachGame() {
		assertEquals(Mode.SCORE, TournamentGames.mode("Thimble", RACES));
		assertEquals(Mode.SCORE, TournamentGames.mode("the Mob Arena", RACES));
		assertEquals(Mode.TIME, TournamentGames.mode("Ice Boat Racing", RACES));
		assertEquals(Mode.WINS, TournamentGames.mode("Sumo", RACES));
	}

	@Test
	void leavesOutVersusGamesWhenTooFewPlayersCome() {
		List<String> pool = List.of("Sumo", "Thimble", "Snake", "Parkour Race");
		assertEquals(List.of("Snake", "Parkour Race"), TournamentGames.choices(pool, RACES, "Thimble", false));
		assertEquals(List.of("Sumo", "Snake", "Parkour Race"), TournamentGames.choices(pool, RACES, "Thimble", true));
	}

	@Test
	void fallsBackToVersusGamesWhenThereIsNothingElse() {
		assertEquals(List.of("Sumo"), TournamentGames.choices(List.of("Sumo", "Boxing"), RACES, "Boxing", false));
	}

	@Test
	void formatsScores() {
		assertEquals("24 points", TournamentGames.scored("Thimble").format(24));
		assertEquals("1 apple", TournamentGames.scored("Snake").format(1));
		assertEquals("wave 6", TournamentGames.scored("Mob Arena").format(6));
	}
}
