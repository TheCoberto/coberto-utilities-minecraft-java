package com.thecoberto.utilities.events;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class OtherEventsTest {
	private static final ZoneId ET = ZoneId.of("America/New_York");
	private static final List<Map<?, ?>> VOTE = List.of(Map.of(
			"title", "Vote", "first", "2026-12-13 20:00", "every-days", 14, "length-days", 7, "note", "Type /vote."));

	private static long at(String time) {
		return LocalDateTime.parse(time).atZone(ET).toEpochSecond();
	}

	@Test
	void beforeTheFirstShowsTheFirst() {
		assertEquals(List.of("Vote: Sunday, December 13 at 8:00 PM Eastern. Type /vote."), OtherEvents.status(VOTE, at("2026-12-04T12:00"), ET));
	}

	@Test
	void duringShowsOnNowUntilTheEnd() {
		assertEquals(List.of("Vote: ON NOW, until Sunday, December 20 at 8:00 PM Eastern. Type /vote."), OtherEvents.status(VOTE, at("2026-12-15T09:00"), ET));
	}

	@Test
	void afterItEndsShowsTheNextOne() {
		assertEquals(List.of("Vote: Sunday, December 27 at 8:00 PM Eastern. Type /vote."), OtherEvents.status(VOTE, at("2026-12-21T09:00"), ET));
	}

	@Test
	void badEntriesAreSkipped() {
		assertTrue(OtherEvents.status(List.of(Map.of("title", "Broken", "first", "soon")), at("2026-12-04T12:00"), ET).isEmpty());
	}
}
