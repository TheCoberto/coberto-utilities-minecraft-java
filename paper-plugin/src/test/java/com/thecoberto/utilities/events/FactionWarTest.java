package com.thecoberto.utilities.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class FactionWarTest {
	@Test
	void countsSaleIncomeFromPostDeathBaseline() {
		double postDeathBalance = 850.00;
		double balanceAfterSale = 858.66;

		assertEquals(8.66, FactionWar.positiveBalanceIncrease(postDeathBalance, balanceAfterSale), 0.005);
	}

	@Test
	void doesNotCountDeathTaxDeductionAsIncome() {
		assertEquals(0, FactionWar.positiveBalanceIncrease(1000.00, 850.00), 0.005);
	}

	@Test
	void excludesTaggedTransfersAndGrantsFromSampledIncome() {
		assertEquals(0, FactionWar.countableBalanceIncrease(1000.00, 1500.00, true), 0.005);
	}

	@Test
	void countsLaterIncomeFromTheResyncedBalance() {
		assertEquals(25, FactionWar.countableBalanceIncrease(1500.00, 1525.00, false), 0.005);
	}

	@Test
	void doesNotCountBlackjackPayoutWhenTheBetWasSampledFirst() {
		// $20,000, bets $15,000 (sampled: $5,000), then a natural pays $37,500.
		double baseline = FactionWar.baselineAfterPayout(5000, 37500);

		assertEquals(0, FactionWar.countableBalanceIncrease(baseline, 42500, false), 0.005);
	}

	@Test
	void countsASaleInTheSameSampleAsAPayout() {
		double baseline = FactionWar.baselineAfterPayout(5000, 37500);

		assertEquals(80, FactionWar.countableBalanceIncrease(baseline, 42580, false), 0.005);
	}

	@Test
	void doesNotCountAWinWhenBetAndPayoutShareASample() {
		double baseline = FactionWar.baselineAfterPayout(1000, 300);

		assertEquals(0, FactionWar.countableBalanceIncrease(baseline, 1150, false), 0.005);
	}
}
