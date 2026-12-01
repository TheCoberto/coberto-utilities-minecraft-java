package com.thecoberto.utilities.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class WeeklyEventTest {
	@Test
	void recognizesPlayerPaymentsAndEssentialsGrants() {
		assertEquals("Nick", UnearnedBalanceCommand.recipient("/pay Nick 500"));
		assertEquals("Nick", UnearnedBalanceCommand.recipient("essentials:eco give Nick 500"));
		assertEquals("Nick", UnearnedBalanceCommand.recipient("/eco set Nick 500"));
	}

	@Test
	void ignoresCommandsThatDoNotTransferOrGrantMoney() {
		assertNull(UnearnedBalanceCommand.recipient("/eco take Nick 500"));
		assertNull(UnearnedBalanceCommand.recipient("/weeklyevent payout parkour Nick 500"));
		assertNull(UnearnedBalanceCommand.recipient("/pay"));
		assertNull(UnearnedBalanceCommand.recipient("/eco give Nick"));
	}
}
