package com.thecoberto.utilities.kingdom;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KingdomBoardTextTest {
	@Test
	void namesAreOnePerLineWithOnlineInBold() {
		assertEquals("3 members · 1 online\n\n**.BOB**\nB\\_K\nDee", KingdomBoard.nameList(List.of(".BOB", "B_K", "Dee"), 1));
		assertEquals("1 member\n\nDee", KingdomBoard.nameList(List.of("Dee"), 0));
	}

	@Test
	void longListsAreCutToFitAField() {
		String text = KingdomBoard.nameList(Collections.nCopies(200, "SixteenLetterNam"), 0);
		assertTrue(text.length() <= 1022, "was " + text.length());
		assertTrue(text.matches("(?s).*\n…and \\d+ more"));
	}

	@Test
	void clanPartsAreSpacedOut() {
		var clan = new Snapshot.Clan("MOOSH", "Mooshroom", List.of("Dr_C"), List.of("Dr_C", ".BOB", ".kin"), 2, 1, 2, 50, List.of(), List.of(), 1);
		assertEquals("👑 Dr\\_C\n\n⚔️ 2 kills · 1 deaths · KDR 2.00\n💰 $50\n\n📅 Founded May 31, 2026\n\n👥 **Members**\n.BOB\n.kin",
				KingdomBoard.clanText(clan, new Snapshot(List.of(), Map.of(), List.of(clan)), "May 31, 2026"));
	}
}
