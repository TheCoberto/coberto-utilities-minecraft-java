package com.thecoberto.utilities.vip;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.types.InheritanceNode;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class LuckPermsVip {
	private final LuckPerms luckPerms;

	LuckPermsVip(LuckPerms luckPerms) {
		this.luckPerms = luckPerms;
	}

	static boolean permanentVip(Node node) {
		return node instanceof InheritanceNode group && group.getGroupName().equals("vip")
				&& node.getValue() && !node.hasExpiry() && node.getContexts().isEmpty();
	}

	boolean hasPermanentVip(UUID uuid) {
		return load(uuid).data().toCollection().stream().anyMatch(LuckPermsVip::permanentVip);
	}

	void grant(UUID uuid) {
		User user = load(uuid);
		if (user.data().toCollection().stream().noneMatch(LuckPermsVip::permanentVip))
			user.data().add(InheritanceNode.builder("vip").build());
		if (user.data().toCollection().stream().noneMatch(LuckPermsVip::permanentVip))
			throw new IllegalStateException("LuckPerms did not retain the permanent vip parent for " + uuid);
		// A prior save may have failed after changing the cached user. Always await a durable save.
		luckPerms.getUserManager().saveUser(user).orTimeout(30, TimeUnit.SECONDS).join();
	}

	private User load(UUID uuid) {
		return luckPerms.getUserManager().loadUser(uuid).orTimeout(30, TimeUnit.SECONDS).join();
	}
}
