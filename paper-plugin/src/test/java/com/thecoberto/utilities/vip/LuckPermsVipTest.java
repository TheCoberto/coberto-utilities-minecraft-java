package com.thecoberto.utilities.vip;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.context.ImmutableContextSet;
import net.luckperms.api.model.data.NodeMap;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.InheritanceNode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class LuckPermsVipTest {
	@Test
	void onlyPositiveUnconditionalPermanentVipInheritanceQualifiesAsLegacyVip() {
		assertTrue(LuckPermsVip.permanentVip(node("vip", true, false, false)));
		assertFalse(LuckPermsVip.permanentVip(node("vip", true, true, false)));
		assertFalse(LuckPermsVip.permanentVip(node("vip", true, false, true)));
		assertFalse(LuckPermsVip.permanentVip(node("vip", false, false, false)));
		assertFalse(LuckPermsVip.permanentVip(node("owner", true, false, false)));
		assertFalse(LuckPermsVip.permanentVip(stub(Node.class, name -> {
			throw new AssertionError("A plain permission must not count as a VIP group");
		})));
	}

	@Test
	void transientVipIsNotGrandfatheredAsPermanentVip() {
		NodeMap persistent = stub(NodeMap.class, name -> switch (name) {
			case "toCollection" -> List.of();
			default -> throw new AssertionError(name);
		});
		User user = stub(User.class, name -> switch (name) {
			case "data" -> persistent;
			case "getNodes" -> List.of(node("vip", true, false, false));
			default -> throw new AssertionError(name);
		});
		assertFalse(new LuckPermsVip(api(user, new AtomicInteger())).hasPermanentVip(UUID.randomUUID()));
	}

	@Test
	void anAlreadyCachedPermanentNodeStillSavesAfterAPreviousSaveFailure() {
		NodeMap persistent = stub(NodeMap.class, name -> switch (name) {
			case "toCollection" -> List.of(node("vip", true, false, false));
			default -> throw new AssertionError("Existing membership must not be changed: " + name);
		});
		User user = stub(User.class, name -> switch (name) {
			case "data" -> persistent;
			default -> throw new AssertionError("Ranks and primary group must be preserved: " + name);
		});
		AtomicInteger saves = new AtomicInteger();
		LuckPermsVip ranks = new LuckPermsVip(api(user, saves));
		UUID uuid = UUID.randomUUID();
		assertThrows(CompletionException.class, () -> ranks.grant(uuid));
		assertDoesNotThrow(() -> ranks.grant(uuid));
		assertEquals(2, saves.get());
	}

	private static LuckPerms api(User user, AtomicInteger saves) {
		UserManager manager = stub(UserManager.class, name -> switch (name) {
			case "loadUser" -> CompletableFuture.completedFuture(user);
			case "saveUser" -> saves.incrementAndGet() == 1
					? CompletableFuture.failedFuture(new IllegalStateException("Storage unavailable"))
					: CompletableFuture.completedFuture(null);
			default -> throw new AssertionError(name);
		});
		return stub(LuckPerms.class, name -> switch (name) {
			case "getUserManager" -> manager;
			default -> throw new AssertionError(name);
		});
	}

	private static InheritanceNode node(String group, boolean value, boolean expires, boolean contextual) {
		ImmutableContextSet contexts = stub(ImmutableContextSet.class, name -> switch (name) {
			case "isEmpty" -> !contextual;
			default -> throw new AssertionError(name);
		});
		return stub(InheritanceNode.class, name -> switch (name) {
			case "getGroupName" -> group;
			case "getValue" -> value;
			case "hasExpiry" -> expires;
			case "getContexts" -> contexts;
			default -> throw new AssertionError(name);
		});
	}

	private static <T> T stub(Class<T> type, Function<String, Object> answer) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
				(proxy, method, args) -> answer.apply(method.getName())));
	}
}
