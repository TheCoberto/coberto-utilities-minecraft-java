package com.thecoberto.utilities.events;

import org.bukkit.configuration.ConfigurationSection;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Events run somewhere else (another server, a script) that the Event History board and /event list
 * too, so everything is in one place. Each repeats on a fixed schedule (weekly-event.yml other-events):
 *
 * <pre>
 *   - title: "🗳️ Legacy Worlds vote"
 *     first: "2026-12-13 20:00"   # local time (timezone)
 *     every-days: 14
 *     length-days: 7               # optional: shown as ON NOW for this long
 *     note: "Bedrock only: join the Legacy Worlds and type /vote."
 * </pre>
 */
final class OtherEvents {
	private static final DateTimeFormatter FIRST = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	private OtherEvents() {
	}

	static List<String> status(List<Map<?, ?>> events, long now, ZoneId zone) {
		List<String> lines = new ArrayList<>();
		for (Map<?, ?> e : events) {
			try {
				String title = String.valueOf(e.get("title"));
				long first = LocalDateTime.parse(String.valueOf(e.get("first")), FIRST).atZone(zone).toEpochSecond();
				long every = number(e.get("every-days"), 7) * 86_400L;
				long length = number(e.get("length-days"), 0) * 86_400L;
				Object note = e.get("note");
				String tail = note == null || String.valueOf(note).isBlank() ? "" : " " + note;
				long start = first;
				if (now >= first) start = first + ((now - first) / every) * every;   // the latest start
				if (now >= start && now < start + length) {
					lines.add(title + ": ON NOW, until " + Weekly.when(start + length, zone) + "." + tail);
				} else {
					if (now >= start) start += every;
					lines.add(title + ": " + Weekly.when(start, zone) + "." + tail);
				}
			} catch (RuntimeException ignored) {
				// a bad entry is skipped
			}
		}
		return lines;
	}

	static List<String> status(ConfigurationSection settings, long now, ZoneId zone) {
		return status(settings.getMapList("other-events"), now, zone);
	}

	private static long number(Object value, long fallback) {
		return value instanceof Number n ? n.longValue() : fallback;
	}
}
