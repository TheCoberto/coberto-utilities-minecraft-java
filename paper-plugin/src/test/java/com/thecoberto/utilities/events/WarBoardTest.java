package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Money;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WarBoardTest {
	@Test
	void battleUsesShortLines() {
		Map<String, double[]> totals = new LinkedHashMap<>();
		totals.put("verdant", new double[] {0, 3330.61, 0, 68});
		totals.put("azure", new double[] {2, 3244.89, 188580, 47});
		Map<String, String> points = new LinkedHashMap<>();
		points.put("Oasis Point (190, -530)", "azure");
		points.put("Far Point (-580, -784)", "");

		assertEquals("-# Until Saturday\n-# Faction switching is locked"
				+ "\n\n**🟢 Verdant Syndicate**\n⚔️ 0 · 💰 " + Money.format(3330.61) + " · 🚩 0m · 🛠️ 68"
				+ "\n\n**🔵 Azure Order**\n⚔️ 2 · 💰 " + Money.format(3244.89) + " · 🚩 52h 23m · 🛠️ 47"
				+ "\n-# ⚔️ kills · 💰 earned · 🚩 point time · 🛠️ service"
				+ "\n\n**Control Points** (color: who holds it)\n🔵 Oasis Point (190, -530)\n⚪ Far Point (-580, -784)",
				FactionWar.battleText("Saturday", totals, points, WeeklyEvent::factionName));
	}

	@Test
	void noScoresYet() {
		assertEquals("-# Until Saturday\n-# Faction switching is locked\n\n*No faction has scored yet.*",
				FactionWar.battleText("Saturday", Map.of(), Map.of(), WeeklyEvent::factionName));
	}
}
