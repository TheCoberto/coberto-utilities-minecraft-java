package com.thecoberto.utilities.events;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class HistoryBoardTest {
	@Test
	void warNamesRepeatedStarsOnce() {
		assertEquals("⚔️ **Faction War** · Dec 26\n🥇 🔵 Azure Order\n⭐ .BOBYKENMARE ×2",
				HistoryBoard.entry("**Dec 26** · ⚔️ Faction War: 🥇 🔵 Azure Order · stars: .BOBYKENMARE, .BOBYKENMARE"));
		assertEquals("⚔️ **Faction War** · Dec 5\n🥇 🔴 Crimson Dominion\n⭐ .kin6872, DrCrobus",
				HistoryBoard.entry("**Dec 5** · ⚔️ Faction War: 🥇 🔴 Crimson Dominion · stars: .kin6872, DrCrobus"));
	}

	@Test
	void winnersAndEmptyEvents() {
		assertEquals("🏁 **Parkour Race** · Dec 25\n🥇 Dr\\_Crobus (18.8s)",
				HistoryBoard.entry("**Dec 25** · 🏁 Race Night: Parkour Race: 🥇 Dr_Crobus (18.8s)"));
		assertEquals("🎁 **Crate Drop** · Dec 19\n🥇 .BOBYKENMARE (4)", HistoryBoard.entry("**Dec 19** · 🎁 Crate Drop: 🥇 .BOBYKENMARE (4)"));
		assertEquals("-# 🏆 Thimble Tournament · Dec 23 · nobody scored", HistoryBoard.entry("**Dec 23** · 🏆 Thimble Tournament: nobody scored"));
		assertEquals("-# ⚔️ Faction War · Dec 2 · no faction scored", HistoryBoard.entry("**Dec 2** · ⚔️ Faction War: no faction scored"));
	}

	@Test
	void limitsEntriesAndKeepsUnknownLines() {
		assertEquals("a\n\nb", HistoryBoard.discord(List.of("a", "b", "c"), 2));
		assertEquals("*No events yet.*", HistoryBoard.discord(List.of(), 6));
	}

	@Test
	void recordsLeaveOutEmptyCategories() {
		WarStats s = new WarStats();
		s.warWon("azure");
		s.played(".BOB", new double[] {0, 441.11, 0, 0}, true, true);
		String text = s.discord(f -> f, 3);
		assertEquals("**Wars won**\nazure: **1**\nverdant: **0**\ncrimson: **0**\n\n**Most wars won**\n1. .BOB (1)\n\n**All-time leaders**\n💰 Earned: .BOB ("
				+ WarStats.amount(1, 441.11) + ")", text);
		assertFalse(text.contains("nobody yet"));
	}
}
