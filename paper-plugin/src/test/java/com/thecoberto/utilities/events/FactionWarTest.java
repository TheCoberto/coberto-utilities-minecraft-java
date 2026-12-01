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
}
