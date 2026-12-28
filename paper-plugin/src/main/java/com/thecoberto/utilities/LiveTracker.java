package com.thecoberto.utilities;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides when the Live Notice speaks. No Bukkit here, so it can be tested on its own. */
final class LiveTracker {
	/** What one check said. uptimeSeconds is -1 unless the channel is live. */
	record Check(State state, long uptimeSeconds) {}

	enum State { LIVE, OFFLINE, UNKNOWN }

	enum Notice { NONE, STARTED, REMINDER }

	/** This many offline answers in a row end the stream, so a dropped connection doesn't announce it twice. */
	static final int OFFLINE_CHECKS = 5;
	/** Checks come about once a minute, never exactly: this much early still counts as on time. */
	private static final long SLACK_MS = 5_000;

	private static final Pattern UPTIME = Pattern.compile("(\\d+) (week|day|hour|minute|second)s?");
	private static final Pattern WHOLE_UPTIME = Pattern.compile("\\d+ (?:week|day|hour|minute|second)s?(?:, \\d+ (?:week|day|hour|minute|second)s?)*");

	private boolean live;
	private int offlineChecks;
	private long lastNotice;

	/** Reads "2 hours, 5 minutes, 1 second" or "name is offline". Anything else (an error) is UNKNOWN. */
	static Check read(int httpStatus, String body) {
		String text = body == null ? "" : body.trim();
		if (httpStatus != 200) return new Check(State.UNKNOWN, -1);
		if (text.endsWith(" is offline")) return new Check(State.OFFLINE, -1);
		if (text.length() > 100 || !WHOLE_UPTIME.matcher(text).matches()) return new Check(State.UNKNOWN, -1);
		long seconds = 0;
		Matcher m = UPTIME.matcher(text);
		while (m.find()) {
			seconds += Long.parseLong(m.group(1)) * switch (m.group(2)) {
				case "week" -> 604_800L;
				case "day" -> 86_400L;
				case "hour" -> 3_600L;
				case "minute" -> 60L;
				default -> 1L;
			};
		}
		return new Check(State.LIVE, seconds);
	}

	/** Takes in one check and says what to announce. A failed check never announces or ends anything. */
	Notice next(Check check, long now, long everyMs) {
		if (check.state() == State.UNKNOWN) return Notice.NONE;
		if (check.state() == State.OFFLINE) {
			if (live && ++offlineChecks >= OFFLINE_CHECKS) live = false;
			return Notice.NONE;
		}
		offlineChecks = 0;
		if (!live) {
			live = true;
			lastNotice = now;
			// Already well into the stream (the server just restarted): don't claim it only started
			return check.uptimeSeconds() * 1000 > everyMs ? Notice.REMINDER : Notice.STARTED;
		}
		if (now - lastNotice < everyMs - SLACK_MS) return Notice.NONE;
		lastNotice = now;
		return Notice.REMINDER;
	}

	boolean live() {
		return live;
	}
}
