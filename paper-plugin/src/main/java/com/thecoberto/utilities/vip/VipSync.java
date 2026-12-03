package com.thecoberto.utilities.vip;

import com.thecoberto.utilities.Msg;
import github.scarsz.discordsrv.DiscordSRV;
import github.scarsz.discordsrv.api.Subscribe;
import github.scarsz.discordsrv.api.events.AccountLinkedEvent;
import github.scarsz.discordsrv.dependencies.jda.api.JDA;
import github.scarsz.discordsrv.dependencies.jda.api.Permission;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Guild;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Member;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Role;
import github.scarsz.discordsrv.dependencies.jda.api.events.guild.member.GuildMemberJoinEvent;
import github.scarsz.discordsrv.dependencies.jda.api.events.guild.member.GuildMemberRoleAddEvent;
import github.scarsz.discordsrv.dependencies.jda.api.exceptions.ErrorResponseException;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.requests.ErrorResponse;
import github.scarsz.discordsrv.dependencies.jda.api.requests.GatewayIntent;
import github.scarsz.discordsrv.dependencies.jda.api.utils.concurrent.Task;
import net.kyori.adventure.text.Component;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.stream.Collectors;

public final class VipSync extends ListenerAdapter implements TabExecutor, AutoCloseable {
	private record Settings(boolean audit, String guild, String vipRole, Set<String> sources) {}

	private final JavaPlugin plugin;
	private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread thread = new Thread(r, "Crobus-VIP");
		thread.setDaemon(true);
		return thread;
	});
	private final Map<String, String> lastResults = new HashMap<>();
	private volatile boolean closed;
	private JDA attached;
	private Settings settings;
	private VipLedger ledger;
	private VipEntitlements engine;
	private String problem = "Starting";
	private long nextScan;

	public VipSync(JavaPlugin plugin) {
		this.plugin = plugin;
		if (!plugin.getDataFolder().toPath().resolve("vip-sync.yml").toFile().exists())
			plugin.saveResource("vip-sync.yml", false);
		plugin.getCommand("vipsync").setExecutor(this);
		plugin.getCommand("vipsync").setTabCompleter(this);
		DiscordSRV.api.subscribe(this);
		submit(this::reload, null);
		worker.scheduleWithFixedDelay(() -> guarded(() -> {
			if (engine == null) return;
			guild();
			if (System.currentTimeMillis() >= nextScan) scan(false);
		}, null), 5, 30, TimeUnit.SECONDS);
	}

	private void reload() throws IOException, InvalidConfigurationException {
		engine = null;
		settings = null;
		YamlConfiguration config = new YamlConfiguration();
		Path folder = plugin.getDataFolder().toPath();
		config.load(folder.resolve("vip-sync.yml").toFile());
		String mode = config.getString("mode", "");
		String guild = config.getString("guild-id", "");
		String vip = config.getString("vip-role-id", "");
		List<String> sources = config.getStringList("qualifying-role-ids");
		if (!Set.of("audit", "live").contains(mode) || !snowflake(guild) || !snowflake(vip)
				|| sources.isEmpty() || sources.stream().anyMatch(id -> !snowflake(id))
				|| sources.contains(vip))
			throw new IOException("Invalid vip-sync.yml: expected audit/live and distinct Discord role IDs");
		ledger = new VipLedger(folder.resolve("vip-entitlements.properties"));
		Settings loaded = new Settings(mode.equals("audit"), guild, vip, Set.copyOf(sources));
		LuckPerms luckPerms = LuckPermsProvider.get();
		LuckPermsVip ranks = new LuckPermsVip(luckPerms);
		if (luckPerms.getGroupManager().loadGroup("vip").orTimeout(30, TimeUnit.SECONDS).join().isEmpty())
			throw new IOException("LuckPerms group vip does not exist; no groups were created");
		settings = loaded;
		engine = new VipEntitlements(ledger, new VipEntitlements.Gateway() {
			@Override public UUID linkedAccount(String discord) {
				return DiscordSRV.getPlugin().getAccountLinkManager().getUuid(discord);
			}
			@Override public boolean hasPermanentVip(UUID minecraft) {
				return ranks.hasPermanentVip(minecraft);
			}
			@Override public void grantVip(UUID minecraft) {
				ranks.grant(minecraft);
			}
			@Override public void giveDiscordVip(String discord) {
				Guild target = guild();
				try {
					target.addRoleToMember(discord, target.getRoleById(settings.vipRole()))
							.reason("Permanent Crobus VIP entitlement").timeout(30, TimeUnit.SECONDS).complete();
				} catch (ErrorResponseException e) {
					if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER) throw e;
					plugin.getLogger().info("VIP " + discord + ": no longer in Discord; permanent award retained.");
				}
			}
		}, settings.vipRole(), settings.sources());
		lastResults.clear();
		nextScan = 0;
		problem = "Waiting for Discord readiness";
		plugin.getLogger().info("VIP sync loaded in " + mode + " mode; " + ledger.size() + " saved entitlements.");
	}

	private synchronized Guild guild() {
		if (closed) throw new IllegalStateException("VIP sync is stopping");
		if (!DiscordSRV.isReady || DiscordSRV.getPlugin().getJda() == null)
			throw new IllegalStateException("DiscordSRV is not ready; VIP delivery is waiting");
		JDA jda = DiscordSRV.getPlugin().getJda();
		if (!jda.getGatewayIntents().contains(GatewayIntent.GUILD_MEMBERS))
			throw new IllegalStateException("Enable Server Members Intent for the DiscordSRV bot before VIP sync");
		Guild guild = jda.getGuildById(settings.guild());
		if (guild == null) throw new IllegalStateException("Configured VIP guild is unavailable");
		Role vip = guild.getRoleById(settings.vipRole());
		if (vip == null || vip.isManaged() || !guild.getSelfMember().hasPermission(Permission.MANAGE_ROLES)
				|| !guild.getSelfMember().canInteract(vip))
			throw new IllegalStateException("Discord VIP role must be unmanaged, below the bot, with Manage Roles allowed");
		if (settings.sources().stream().anyMatch(id -> guild.getRoleById(id) == null))
			throw new IllegalStateException("A configured qualifying Discord role no longer exists");
		if (attached != jda) {
			if (attached != null) attached.removeEventListener(this);
			jda.addEventListener(this);
			attached = jda;
		}
		return guild;
	}

	@Override
	public void onGuildMemberRoleAdd(GuildMemberRoleAddEvent event) {
		Set<String> roles = roles(event.getMember());
		// Retain the qualifying add even if the managed role disappears before the worker runs.
		event.getRoles().forEach(role -> roles.add(role.getId()));
		memberEvent(event.getGuild().getId(), event.getUser().getId(), Set.copyOf(roles));
	}

	@Override
	public void onGuildMemberJoin(GuildMemberJoinEvent event) {
		memberEvent(event.getGuild().getId(), event.getUser().getId(), Set.copyOf(roles(event.getMember())));
	}

	private void memberEvent(String guild, String discord, Set<String> roles) {
		submit(() -> {
			if (engine != null && settings.guild().equals(guild)) {
				guild();
				process(discord, roles, false);
			}
		}, null);
	}

	@Subscribe
	public void onLinked(AccountLinkedEvent event) {
		String discord = event.getUser().getId();
		submit(() -> {
			if (engine == null) throw new IllegalStateException("VIP sync is unavailable; check /vipsync status");
			Guild guild = guild();
			try {
				Member member = guild.retrieveMemberById(discord, true).timeout(30, TimeUnit.SECONDS).complete();
				process(discord, roles(member), false);
			} catch (ErrorResponseException e) {
				if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER) throw e;
				plugin.getLogger().info("VIP link " + discord + ": not in guild; checking saved entitlement only.");
				process(discord, Set.of(), false);
			}
		}, null);
	}

	private static Set<String> roles(Member member) {
		return member.getRoles().stream().map(Role::getId).collect(Collectors.toCollection(HashSet::new));
	}

	private VipEntitlements.Result process(String discord, Set<String> roles, boolean forceAudit) throws IOException {
		VipEntitlements.Result result = engine.process(discord, roles, forceAudit || settings.audit());
		if (result.relevant() && (forceAudit || result.changed()
				|| !result.description().equals(lastResults.get(discord)))) {
			String line = "VIP " + discord + ": " + result.description();
			if (result.description().startsWith("CONFLICT")) plugin.getLogger().warning(line);
			else plugin.getLogger().info(line);
			lastResults.put(discord, result.description());
		}
		return result;
	}

	private void scan(boolean forceAudit) throws IOException {
		Guild guild = guild();
		CompletableFuture<List<Member>> members = new CompletableFuture<>();
		Task<List<Member>> task = guild.loadMembers();
		task.onSuccess(members::complete).onError(members::completeExceptionally);
		List<Member> loaded;
		try {
			loaded = members.orTimeout(60, TimeUnit.SECONDS).join();
		} finally {
			if (members.isCompletedExceptionally()) task.cancel();
		}
		int failed = 0;
		for (Member member : loaded) {
			if (closed) return;
			try {
				process(member.getId(), roles(member), forceAudit);
			} catch (IOException | RuntimeException e) {
				failed++;
				plugin.getLogger().log(Level.SEVERE, "VIP delivery failed for " + member.getId() + "; will retry.", e);
			}
		}
		nextScan = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(5);
		if (failed != 0) throw new IOException("VIP scan had " + failed + " failed deliveries; inspect server log");
		problem = "";
		plugin.getLogger().info("VIP " + (forceAudit || settings.audit() ? "audit" : "live")
				+ " scan complete: " + loaded.size() + " Discord members, " + ledger.size() + " saved entitlements.");
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!sender.hasPermission("cobertoutilities.admin")) {
			Msg.error(sender, "You don't have permission to manage VIP sync.");
			return true;
		}
		String action = args.length == 0 ? "status" : args[0];
		if (action.equals("transfer")) {
			if (args.length != 3 || !snowflake(args[1])) return false;
			UUID target;
			try {
				target = UUID.fromString(args[2]);
			} catch (IllegalArgumentException e) {
				Msg.error(sender, "Use the target account's Minecraft UUID, not a player name.");
				return true;
			}
			submit(() -> {
				if (engine == null || settings.audit()) throw new IllegalStateException("Transfers require live VIP sync");
				guild();
				UUID old = engine.transfer(args[1], target);
				plugin.getLogger().warning("VIP TRANSFER by " + sender.getName() + ": Discord " + args[1]
						+ " from Minecraft " + old + " to " + target);
				VipEntitlements.Result result = process(args[1], Set.of(), false);
				reply(sender, "VIP binding transferred from " + old + " to " + target + ". " + result.description());
			}, sender);
			return true;
		}
		if (args.length > 2 || !List.of("status", "reload", "audit", "scan", "inspect").contains(action)
				|| (action.equals("inspect") ? args.length != 2 || !snowflake(args[1]) : args.length > 1))
			return false;
		submit(() -> {
			switch (action) {
				case "reload" -> {
					reload();
					reply(sender, "VIP config reloaded. Mode: " + (settings.audit() ? "audit" : "live"));
				}
				case "scan", "audit" -> {
					if (engine == null) throw new IllegalStateException("VIP sync is unavailable; reload after fixing the log error");
					scan(action.equals("audit"));
					reply(sender, "VIP scan finished. Review per-account results in the server log.");
				}
				case "inspect" -> {
					if (engine == null) throw new IllegalStateException("VIP ledger is unavailable; check the server log");
					VipLedger.Entry entry = ledger.get(args[1]);
					reply(sender, entry == null ? "No saved entitlement for " + args[1] : args[1] + ": " + entry);
				}
				default -> reply(sender, "VIP sync: " + (engine == null ? "unavailable"
						: settings.audit() ? "AUDIT (no grants)" : "LIVE") + "; saved="
						+ (ledger == null ? "unavailable" : ledger.size()) + "; "
						+ (problem.isEmpty() ? "Discord ready" : problem));
			}
		}, sender);
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		return sender.hasPermission("cobertoutilities.admin") && args.length == 1
				? Msg.matching(List.of("status", "audit", "scan", "inspect", "transfer", "reload"), args[0]) : List.of();
	}

	private static boolean snowflake(String value) {
		return value.matches("[0-9]{17,20}");
	}

	@FunctionalInterface
	private interface Work {
		void run() throws IOException, InvalidConfigurationException;
	}

	private void submit(Work work, CommandSender sender) {
		if (closed) return;
		try {
			worker.execute(() -> guarded(work, sender));
		} catch (RejectedExecutionException e) {
			if (!closed) throw e;
		}
	}

	private void guarded(Work work, CommandSender sender) {
		if (closed) return;
		try {
			work.run();
		} catch (IOException | InvalidConfigurationException | RuntimeException e) {
			String description = e.getClass().getSimpleName() + ": " + e.getMessage();
			if (!description.equals(problem)) plugin.getLogger().log(Level.SEVERE, "VIP sync: " + description, e);
			problem = description;
			if (sender != null) reply(sender, "VIP sync failed; no success assumed. Check /vipsync status and server log.");
		}
	}

	private void reply(CommandSender sender, String text) {
		if (!closed && plugin.isEnabled())
			plugin.getServer().getScheduler().runTask(plugin, () -> sender.sendMessage(Component.text(text)));
	}

	@Override
	public void close() {
		synchronized (this) {
			closed = true;
			DiscordSRV.api.unsubscribe(this);
			if (attached != null) attached.removeEventListener(this);
		}
		worker.shutdownNow();
		try {
			if (!worker.awaitTermination(5, TimeUnit.SECONDS))
				plugin.getLogger().warning("VIP worker still stopping; saved bindings protect pending deliveries.");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			plugin.getLogger().warning("Interrupted while stopping VIP sync; inspect pending awards on next start.");
		}
	}
}
