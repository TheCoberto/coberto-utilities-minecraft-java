package com.thecoberto.utilities;

import com.thecoberto.utilities.LiveTracker.Check;
import com.thecoberto.utilities.LiveTracker.Notice;
import com.thecoberto.utilities.LiveTracker.State;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveTrackerTest {
	private static final long MINUTE = 60_000, EVERY = 10 * MINUTE;
	private static final Check OFFLINE = new Check(State.OFFLINE, -1), UNKNOWN = new Check(State.UNKNOWN, -1);

	private final LiveTracker tracker = new LiveTracker();

	private Notice at(long minute, Check check) {
		return tracker.next(check, minute * MINUTE, EVERY);
	}

	private static Check live(long minutes) {
		return new Check(State.LIVE, minutes * 60);
	}

	@Test
	void readsTheAnswers() {
		assertEquals(OFFLINE, LiveTracker.read(200, "crobuslive is offline\n"));
		assertEquals(new Check(State.LIVE, 5 * 3600 + 29 * 60 + 54), LiveTracker.read(200, "5 hours, 29 minutes, 54 seconds"));
		assertEquals(new Check(State.LIVE, 1), LiveTracker.read(200, "1 second"));
		assertEquals(new Check(State.LIVE, 86_400 + 60), LiveTracker.read(200, "1 day, 1 minute"));
	}

	@Test
	void errorsAreNeverLive() {
		assertEquals(UNKNOWN, LiveTracker.read(500, "5 minutes"));
		assertEquals(UNKNOWN, LiveTracker.read(200, "Rate limited, try again in 30 seconds"));
		assertEquals(UNKNOWN, LiveTracker.read(200, "<html>1 hour</html>"));
		assertEquals(UNKNOWN, LiveTracker.read(200, ""));
		assertEquals(UNKNOWN, LiveTracker.read(0, null));
	}

	@Test
	void announcesTheStartThenEveryTenMinutes() {
		assertEquals(Notice.NONE, at(0, OFFLINE));
		StringBuilder said = new StringBuilder();
		for (int m = 1; m <= 31; m++) {
			Notice notice = at(m, live(m));
			if (notice != Notice.NONE) said.append(m).append(notice == Notice.STARTED ? "S " : "R ");
		}
		assertEquals("1S 11R 21R 31R ", said.toString());
	}

	@Test
	void aCheckThatComesSlightlyEarlyStillCounts() {
		tracker.next(live(1), 0, EVERY);
		assertEquals(Notice.REMINDER, tracker.next(live(11), EVERY - 300, EVERY));
	}

	@Test
	void shortDropsAndFailedChecksDontRestartTheStream() {
		assertEquals(Notice.STARTED, at(0, live(1)));
		for (int m = 1; m < LiveTracker.OFFLINE_CHECKS; m++) assertEquals(Notice.NONE, at(m, OFFLINE));
		assertEquals(Notice.NONE, at(5, live(1)));
		for (int m = 6; m < 30; m++) assertEquals(Notice.NONE, at(m, UNKNOWN));
		assertTrue(tracker.live());
		assertEquals(Notice.REMINDER, at(30, live(26)));
	}

	@Test
	void silentAfterTheStreamAndAnnouncesTheNextOne() {
		at(0, live(1));
		for (int m = 1; m <= 60; m++) assertEquals(Notice.NONE, at(m, OFFLINE));
		assertFalse(tracker.live());
		assertEquals(Notice.STARTED, at(61, live(1)));
	}

	@Test
	void afterARestartMidStreamItOnlyReminds() {
		assertEquals(Notice.REMINDER, at(0, live(90)));
		assertEquals(Notice.NONE, at(5, live(95)));
		assertEquals(Notice.REMINDER, at(10, live(100)));
	}
}
