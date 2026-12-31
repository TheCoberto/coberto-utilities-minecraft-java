package com.thecoberto.utilities.market;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarketBoardStallsTest {
	@Test
	void emptyStallsAreOneSmallLine() {
		YamlConfiguration y = new YamlConfiguration();
		y.set("1.owner", ".BOB");
		y.set("1.listings", List.of());
		y.set("2.owner", "Dee");
		y.set("2.listings", List.of("Bread $2"));

		assertEquals("-# Stall 1 · .BOB · nothing for sale\n**Stall 2** · Dee\n  Bread $2\n\n-# No fees at stalls. Free stalls: `/stall claim`",
				MarketBoard.stalls(y));
	}
}
