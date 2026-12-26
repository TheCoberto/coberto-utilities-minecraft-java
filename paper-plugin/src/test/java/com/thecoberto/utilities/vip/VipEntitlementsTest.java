package com.thecoberto.utilities.vip;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VipEntitlementsTest {
	private static final String DISCORD = "1414984724996296716";
	private static final String OTHER = "1460981932643844197";
	private static final String VIP = "1427683550857269268";
	private static final String BOOST = "1466034856596082913";
	private static final String TWITCH = "1462393654105608232";
	@TempDir Path folder;
	private Path file;
	private VipLedger ledger;
	private FakeGateway gateway;
	private VipEntitlements engine;
	private final UUID javaPlayer = UUID.randomUUID();
	private final UUID bedrockPlayer = UUID.fromString("00000000-0000-0000-0009-01f123456789");

	@BeforeEach
	void setup() throws IOException {
		file = folder.resolve("vip-entitlements.properties");
		ledger = new VipLedger(file);
		gateway = new FakeGateway();
		rebuild();
	}

	private void rebuild() {
		engine = new VipEntitlements(ledger, gateway, VIP, Set.of(BOOST, TWITCH));
	}

	@Test
	void boosterGetsPermanentVipForTheLinkedJavaUuid() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		assertEquals(Set.of(javaPlayer), gateway.vip);
		assertEquals(Set.of(DISCORD), gateway.discordVip);
		assertTrue(ledger.get(DISCORD).delivered());
		assertEquals(javaPlayer, ledger.get(DISCORD).minecraft());
	}

	@Test
	void twitchEligibilitySurvivesExpiryRestartAndDelayedBedrockLink() throws IOException {
		engine.process(DISCORD, Set.of(TWITCH), false);
		assertNull(ledger.get(DISCORD).minecraft());
		assertEquals(0, gateway.grants);
		ledger = new VipLedger(file);
		rebuild();
		gateway.links.put(DISCORD, bedrockPlayer);
		engine.process(DISCORD, Set.of(), false);
		assertEquals(Set.of(bedrockPlayer), gateway.vip);
		assertEquals(TWITCH, ledger.get(DISCORD).source());
	}

	@Test
	void staffAssignedDiscordVipIsDonationEligibility() throws IOException {
		engine.process(DISCORD, Set.of(VIP), false);
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(VIP), false);
		assertEquals("discord-vip", ledger.get(DISCORD).source());
		assertEquals(Set.of(javaPlayer), gateway.vip);
	}

	@Test
	void existingPermanentMinecraftVipBackfillsDiscordWithoutReplacingTheRank() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		gateway.vip.add(javaPlayer);
		engine.process(DISCORD, Set.of(), false);
		assertEquals("legacy-minecraft-vip", ledger.get(DISCORD).source());
		assertEquals(Set.of(DISCORD), gateway.discordVip);
		assertEquals(Set.of(javaPlayer), gateway.vip);
	}

	@Test
	void unqualifiedPlayerReceivesNothing() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		assertFalse(engine.process(DISCORD, Set.of("unrelated-role"), false).relevant());
		assertEquals(0, ledger.size());
		assertFalse(Files.exists(file));
		assertEquals(0, gateway.grants);
	}

	@Test
	void auditIncludingLegacyVipMakesNoChanges() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		assertTrue(engine.process(DISCORD, Set.of(BOOST), true).description().contains("AUDIT"));
		gateway.vip.add(javaPlayer);
		engine.process(DISCORD, Set.of(), true);
		assertEquals(0, ledger.size());
		assertFalse(Files.exists(file));
		assertEquals(0, gateway.grants);
		assertTrue(gateway.discordVip.isEmpty());
	}

	@Test
	void repeatedEventsRoleLossAndUnlinkNeverRevokeOrRepeatDelivery() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		engine.process(DISCORD, Set.of(VIP), false);
		gateway.links.remove(DISCORD);
		engine.process(DISCORD, Set.of(), false);
		assertEquals(Set.of(javaPlayer), gateway.vip);
		assertEquals(1, gateway.grants);
		assertTrue(ledger.get(DISCORD).delivered());
	}

	@Test
	void relinkingAfterRestartCannotFarmAnotherPermanentRank() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		ledger = new VipLedger(file);
		rebuild();
		gateway.links.put(DISCORD, bedrockPlayer);
		assertTrue(engine.process(DISCORD, Set.of(TWITCH), false).description().startsWith("CONFLICT"));
		assertEquals(Set.of(javaPlayer), gateway.vip);
		assertEquals(javaPlayer, ledger.get(DISCORD).minecraft());
	}

	@Test
	void anotherDiscordCannotClaimTheSameMinecraftBinding() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		gateway.links.put(OTHER, javaPlayer);
		assertTrue(engine.process(OTHER, Set.of(BOOST), false).description().startsWith("CONFLICT"));
		assertNull(ledger.get(OTHER).minecraft());
		assertTrue(gateway.discordVip.contains(OTHER));
		assertEquals(1, gateway.grants);
		gateway.links.put(OTHER, bedrockPlayer);
		engine.process(OTHER, Set.of(), false);
		assertEquals(bedrockPlayer, ledger.get(OTHER).minecraft());
	}

	@Test
	void aClaimedMinecraftVipCannotCreateNewLegacyEntitlementsForAlternateDiscordAccounts() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		gateway.links.remove(DISCORD);
		gateway.links.put(OTHER, javaPlayer);
		assertFalse(engine.process(OTHER, Set.of(), false).relevant());
		assertNull(ledger.get(OTHER));
		gateway.links.put(OTHER, bedrockPlayer);
		assertFalse(engine.process(OTHER, Set.of(), false).relevant());
		assertEquals(Set.of(javaPlayer), gateway.vip);
	}

	@Test
	void failedEntitlementWriteNeverGrantsRolesOrUpdatesMemory() throws IOException {
		Files.createDirectory(folder.resolve("vip-entitlements.properties.tmp"));
		gateway.links.put(DISCORD, javaPlayer);
		assertThrows(IOException.class, () -> engine.process(DISCORD, Set.of(BOOST), false));
		assertNull(ledger.get(DISCORD));
		assertEquals(0, gateway.grants);
		assertTrue(gateway.discordVip.isEmpty());
	}

	@Test
	void failedBindingWriteCannotGrantMinecraftVip() throws IOException {
		engine.process(DISCORD, Set.of(BOOST), false);
		Files.createDirectory(folder.resolve("vip-entitlements.properties.tmp"));
		gateway.links.put(DISCORD, javaPlayer);
		assertThrows(IOException.class, () -> engine.process(DISCORD, Set.of(VIP), false));
		assertNull(ledger.get(DISCORD).minecraft());
		assertEquals(0, gateway.grants);
	}

	@Test
	void failedLuckPermsSaveRetainsBindingAndRetriesOnlyThatUuid() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		gateway.failGrant = true;
		assertThrows(IllegalStateException.class, () -> engine.process(DISCORD, Set.of(BOOST), false));
		assertEquals(javaPlayer, new VipLedger(file).get(DISCORD).minecraft());
		assertFalse(ledger.get(DISCORD).delivered());
		gateway.failGrant = false;
		engine.process(DISCORD, Set.of(), false);
		assertTrue(ledger.get(DISCORD).delivered());
		assertEquals(Set.of(javaPlayer), gateway.vip);
	}

	@Test
	void discordFailureDoesNotRollBackSuccessfulMinecraftDelivery() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		gateway.failDiscord = true;
		assertThrows(IllegalStateException.class, () -> engine.process(DISCORD, Set.of(BOOST), false));
		assertTrue(new VipLedger(file).get(DISCORD).delivered());
		gateway.failDiscord = false;
		engine.process(DISCORD, Set.of(), false);
		assertEquals(1, gateway.grants);
		assertEquals(Set.of(DISCORD), gateway.discordVip);
	}

	@Test
	void aFailedReceiptWriteAfterGrantCannotLoseTheBindingOrAwardASecondAccount() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		Path temp = folder.resolve("vip-entitlements.properties.tmp");
		gateway.afterGrant = () -> {
			try {
				Files.createDirectory(temp);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		};
		assertThrows(IOException.class, () -> engine.process(DISCORD, Set.of(BOOST), false));
		ledger = new VipLedger(file);
		assertEquals(javaPlayer, ledger.get(DISCORD).minecraft());
		assertFalse(ledger.get(DISCORD).delivered());
		rebuild();
		gateway.links.put(DISCORD, bedrockPlayer);
		assertTrue(engine.process(DISCORD, Set.of(VIP), false).description().startsWith("CONFLICT"));
		gateway.links.put(DISCORD, javaPlayer);
		gateway.afterGrant = null;
		Files.delete(temp);
		engine.process(DISCORD, Set.of(), false);
		assertTrue(ledger.get(DISCORD).delivered());
		assertEquals(Set.of(javaPlayer), gateway.vip);
	}

	@Test
	void aLinkChangedDuringBindingIsHeldRatherThanGivenToTheNewAccount() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		gateway.changeLinkOnRecheck = bedrockPlayer;
		assertTrue(engine.process(DISCORD, Set.of(BOOST), false).description().contains("Link changed"));
		assertEquals(javaPlayer, new VipLedger(file).get(DISCORD).minecraft());
		assertEquals(0, gateway.grants);
		assertTrue(engine.process(DISCORD, Set.of(VIP), false).description().startsWith("CONFLICT"));
	}

	@Test
	void manualRemovalOfDeliveredMinecraftVipIsNotUndoneAutomatically() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		gateway.vip.clear();
		engine.process(DISCORD, Set.of(VIP), false);
		assertTrue(gateway.vip.isEmpty());
		assertEquals(1, gateway.grants);
	}

	@Test
	void staffTransferRequiresTheNewLinkAndRemovalOfTheOldVipNode() throws IOException {
		gateway.links.put(DISCORD, javaPlayer);
		engine.process(DISCORD, Set.of(BOOST), false);
		assertThrows(IllegalStateException.class, () -> engine.transfer(DISCORD, bedrockPlayer));
		gateway.links.put(DISCORD, bedrockPlayer);
		assertThrows(IllegalStateException.class, () -> engine.transfer(DISCORD, bedrockPlayer));
		gateway.vip.remove(javaPlayer);
		assertEquals(javaPlayer, engine.transfer(DISCORD, bedrockPlayer));
		engine.process(DISCORD, Set.of(VIP), false);
		assertEquals(Set.of(bedrockPlayer), gateway.vip);
		assertEquals(bedrockPlayer, new VipLedger(file).get(DISCORD).minecraft());
	}

	@Test
	void corruptOrIncompleteLedgerFailsClosed() throws IOException {
		for (String invalid : invalidLedgers()) {
			Files.writeString(file, invalid);
			assertThrows(IOException.class, () -> new VipLedger(file), invalid);
		}
	}

	private static String[] invalidLedgers() {
		String prefix = "schema=1\n" + DISCORD + ".source=boost\n" + DISCORD + ".earned=2026-12-03T03:00:00Z\n";
		return new String[] {
				"", "schema=2\n", "schema=1\nunknown=value\n", prefix,
				prefix + DISCORD + ".minecraft=\n" + DISCORD + ".delivered=true\n",
				prefix + DISCORD + ".minecraft=bad\n" + DISCORD + ".delivered=false\n"
		};
	}

	private static final class FakeGateway implements VipEntitlements.Gateway {
		final Map<String, UUID> links = new HashMap<>();
		final Set<UUID> vip = new HashSet<>();
		final Set<String> discordVip = new HashSet<>();
		int grants;
		int lookups;
		boolean failGrant;
		boolean failDiscord;
		Runnable afterGrant;
		UUID changeLinkOnRecheck;

		@Override public UUID linkedAccount(String discord) {
			if (++lookups == 2 && changeLinkOnRecheck != null) links.put(discord, changeLinkOnRecheck);
			return links.get(discord);
		}
		@Override public boolean hasPermanentVip(UUID minecraft) {
			return vip.contains(minecraft);
		}
		@Override public void grantVip(UUID minecraft) {
			grants++;
			vip.add(minecraft);
			if (failGrant) throw new IllegalStateException("LuckPerms save failed");
			if (afterGrant != null) afterGrant.run();
		}
		@Override public void giveDiscordVip(String discord) {
			if (failDiscord) throw new IllegalStateException("Discord rejected role assignment");
			discordVip.add(discord);
		}
	}
}
