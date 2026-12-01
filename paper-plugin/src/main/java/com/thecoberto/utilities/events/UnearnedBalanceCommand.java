package com.thecoberto.utilities.events;

import java.util.Locale;

final class UnearnedBalanceCommand {
	private UnearnedBalanceCommand() {}

	static String recipient(String commandLine) {
		if (commandLine == null || commandLine.isBlank()) return null;
		String[] args = commandLine.trim().split("\\s+");
		String command = baseCommand(args[0]);
		if (command.equals("pay")) return args.length > 2 ? args[1] : null;
		if (!command.equals("eco") && !command.equals("economy")) return null;
		if (args.length < 4) return null;
		String action = baseCommand(args[1]);
		return action.equals("give") || action.equals("set") ? args[2] : null;
	}

	private static String baseCommand(String token) {
		String name = token;
		while (name.startsWith("/")) name = name.substring(1);
		int namespace = name.lastIndexOf(':');
		if (namespace >= 0) name = name.substring(namespace + 1);
		return name.toLowerCase(Locale.ROOT);
	}
}
