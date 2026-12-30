package com.thecoberto.utilities;

import com.thecoberto.utilities.MoonMoods.Mood;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoonMoodsTest {
	@Test
	void picksByWeight() {
		Map<Mood, Double> w = new EnumMap<>(Mood.class);
		w.put(Mood.LUCKY, 40.0);
		w.put(Mood.PAYDAY, 0.0); // turned off
		w.put(Mood.TAX, 60.0);
		assertEquals(Mood.LUCKY, MoonMoods.pick(w, 0));
		assertEquals(Mood.LUCKY, MoonMoods.pick(w, 0.399));
		assertEquals(Mood.TAX, MoonMoods.pick(w, 0.401));
		assertEquals(Mood.TAX, MoonMoods.pick(w, 1));
	}

	@Test
	void knowsSleepCommands() {
		for (String s : new String[] {"/sleep", "/SLEEP", "/sleep-most:sleep", "/sm sleep", "/sleepmost  sleep"}) assertTrue(MoonMoods.isSleepCommand(s), s);
		for (String s : new String[] {"/", "/sm", "/sm info", "/home sleep", "/msg Pete sleep"}) assertFalse(MoonMoods.isSleepCommand(s), s);
	}

	@Test
	void nothingToPick() {
		assertNull(MoonMoods.pick(Map.of(), 0.5));
		assertNull(MoonMoods.pick(Map.of(Mood.TAX, 0.0), 0.5));
	}

	@Test
	void defaultOddsAreFortyThirtyThirty() {
		double good = 0, bad = 0;
		for (Mood m : Mood.values()) {
			if (m.bad) bad += m.weight;
			else if (m != Mood.TAX) good += m.weight;
		}
		assertEquals(40, good);
		assertEquals(30, bad);
		assertEquals(30, Mood.TAX.weight);
	}

	@Test
	void paydayStopsAtTheCap() {
		assertEquals(5, MoonMoods.payout(5, 0, 150));
		assertEquals(2, MoonMoods.payout(5, 148, 150));
		assertEquals(0, MoonMoods.payout(5, 150, 150));
		assertEquals(0, MoonMoods.payout(5, 200, 150)); // cap lowered mid-night
	}
}
