package com.thecoberto.utilities.market;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MarketBoardSpendingTest {
	@Test
	void blackjackIsVisibleOnAnEmptyDay() {
		String summary = MarketBoard.spendingSummary(new Spending.Ledger());

		assertTrue(summary.contains("Blackjack"));
		assertTrue(summary.contains("0 hands"));
		assertTrue(summary.contains("$0 bet"));
		assertTrue(summary.contains("$0 paid out"));
	}

	@Test
	void slotsActivityDoesNotHideTheUnusedBlackjackCategory() {
		var day = new Spending.Ledger();
		day.add(new Spending.Purchase("Player", Spending.SLOTS, "Pair", "The Oasis", 100, 150));

		String summary = MarketBoard.spendingSummary(day);

		assertTrue(summary.contains("Slots"));
		assertTrue(summary.contains("1 spin"));
		assertTrue(summary.contains("$100 bet"));
		assertTrue(summary.contains("$150 paid out"));
		assertTrue(summary.contains("Blackjack"));
		assertTrue(summary.contains("0 hands"));
	}

	@Test
	void blackjackTotalsIncludeWinsPushesAndLosses() {
		var day = new Spending.Ledger();
		day.add(new Spending.Purchase("Player", Spending.BLACKJACK, "Natural Blackjack", "The Oasis", 150, 375));
		day.add(new Spending.Purchase("Player", Spending.BLACKJACK, "push", "The Oasis", 150, 150));
		day.add(new Spending.Purchase("Player", Spending.BLACKJACK, "loss", "The Oasis", 150, 0));

		String summary = MarketBoard.spendingSummary(day);

		assertTrue(summary.contains("3 hands"));
		assertTrue(summary.contains("$450 bet"));
		assertTrue(summary.contains("$525 paid out"));
	}
}
