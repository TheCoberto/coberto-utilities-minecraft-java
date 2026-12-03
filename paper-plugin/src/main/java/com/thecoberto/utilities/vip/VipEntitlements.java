package com.thecoberto.utilities.vip;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

final class VipEntitlements {
	interface Gateway {
		UUID linkedAccount(String discord);
		boolean hasPermanentVip(UUID minecraft);
		void grantVip(UUID minecraft);
		void giveDiscordVip(String discord);
	}

	record Result(boolean relevant, boolean changed, String description) {}

	private final VipLedger ledger;
	private final Gateway gateway;
	private final String vipRole;
	private final Set<String> qualifyingRoles;

	VipEntitlements(VipLedger ledger, Gateway gateway, String vipRole, Set<String> qualifyingRoles) {
		this.ledger = ledger;
		this.gateway = gateway;
		this.vipRole = vipRole;
		this.qualifyingRoles = Set.copyOf(qualifyingRoles);
	}

	Result process(String discord, Set<String> roles, boolean audit) throws IOException {
		VipLedger.Entry entry = ledger.get(discord);
		UUID linked = gateway.linkedAccount(discord);
		String source = roles.contains(vipRole) ? "discord-vip"
				: roles.stream().filter(qualifyingRoles::contains).sorted().findFirst().orElse(null);
		if (entry == null && source == null && linked != null && ledger.canBind(discord, linked)
				&& gateway.hasPermanentVip(linked))
			source = "legacy-minecraft-vip";
		if (entry == null && source == null) return new Result(false, false, "Not eligible");
		boolean changed = entry == null;
		// Eligibility must survive role expiry even when a conflicting link needs staff help.
		if (entry == null && !audit) ledger.earn(discord, source);
		String conflict = null;
		if (entry != null && linked != null && entry.minecraft() != null && !linked.equals(entry.minecraft()))
			conflict = "CONFLICT: bound to " + entry.minecraft()
					+ ", currently linked to " + linked + "; staff review required";
		else if (linked != null && !ledger.canBind(discord, linked))
			conflict = "CONFLICT: Minecraft account belongs to another entitlement";
		if (conflict != null) {
			if (!audit && !roles.contains(vipRole)) {
				gateway.giveDiscordVip(discord);
				changed = true;
			}
			return new Result(true, changed && !audit, conflict);
		}
		if (audit) {
			return new Result(true, false, "AUDIT: source=" + (entry == null ? source : entry.source())
					+ ", linked=" + linked + ", bound=" + (entry == null ? null : entry.minecraft())
					+ ", add Discord VIP=" + !roles.contains(vipRole)
					+ ", deliver Minecraft VIP=" + (linked != null && (entry == null || !entry.delivered())));
		}

		if (linked != null) {
			entry = ledger.get(discord);
			if (entry.minecraft() == null) {
				ledger.bind(discord, linked);
				changed = true;
			}
			if (!ledger.get(discord).delivered()) {
				// Recheck after persistence: a queued link event must not follow a newer relink.
				if (!linked.equals(gateway.linkedAccount(discord)))
					return new Result(true, true, "Link changed during delivery; bound award held for staff review");
				gateway.grantVip(linked);
				ledger.delivered(discord);
				changed = true;
			}
		}
		if (!roles.contains(vipRole)) {
			gateway.giveDiscordVip(discord);
			changed = true;
		}
		return new Result(true, changed, "Permanent VIP: source=" + ledger.get(discord).source()
				+ ", bound=" + ledger.get(discord).minecraft() + ", delivered=" + ledger.get(discord).delivered());
	}

	UUID transfer(String discord, UUID target) throws IOException {
		VipLedger.Entry entry = ledger.get(discord);
		if (entry == null || entry.minecraft() == null) throw new IllegalStateException("No bound award to transfer");
		if (!target.equals(gateway.linkedAccount(discord)))
			throw new IllegalStateException("Link the target Minecraft UUID to this Discord account first");
		if (target.equals(entry.minecraft())) throw new IllegalStateException("Already bound to that Minecraft UUID");
		if (gateway.hasPermanentVip(entry.minecraft()))
			throw new IllegalStateException("Staff must review and remove the old account's direct permanent vip parent first");
		ledger.transfer(discord, target);
		return entry.minecraft();
	}
}
