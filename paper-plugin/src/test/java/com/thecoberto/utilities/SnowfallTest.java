package com.thecoberto.utilities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnowfallTest {
	/** Height of a normal mob jump, and of a fence's collision box. */
	private static final double JUMP = 1.2522, FENCE = 1.5;

	/** Snow of n layers is only solid up to n - 1 of them, 1/8 block each. */
	private static double ground(int layers) {
		return (layers - 1) / 8.0;
	}

	@Test
	void theMostLayersStillKeepAnimalsIn() {
		assertTrue(ground(Snowfall.FENCE_SAFE_LAYERS) + JUMP < FENCE);
		assertTrue(ground(Snowfall.FENCE_SAFE_LAYERS + 1) + JUMP > FENCE);
	}

	@Test
	void boxCornersInAnyOrder() {
		Snowfall.Box box = Snowfall.Box.parse("fred 36 95 -192 -5 68 -216");
		assertTrue(box.contains(-5, 68, -216));
		assertTrue(box.contains(36, 95, -192));
		assertFalse(box.contains(10, 67, -200));
		assertFalse(box.contains(37, 70, -200));
	}

	@Test
	void unreadableBoxIsNull() {
		assertNull(Snowfall.Box.parse("fred 1 2 3"));
		assertNull(Snowfall.Box.parse("fred a 2 3 4 5 6"));
	}
}
