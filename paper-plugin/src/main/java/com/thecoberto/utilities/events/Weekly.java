package com.thecoberto.utilities.events;

import org.bukkit.configuration.ConfigurationSection;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/** A weekly time ("SATURDAY", "20:00") in a time zone. */
record Weekly(DayOfWeek day, LocalTime time, ZoneId zone) {
	static Weekly of(ConfigurationSection section, String defaultDay, String defaultTime, ZoneId zone) {
		DayOfWeek day;
		LocalTime time;
		try {
			day = DayOfWeek.valueOf(section == null ? defaultDay : section.getString("day", defaultDay).toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			day = DayOfWeek.valueOf(defaultDay);
		}
		try {
			time = LocalTime.parse(section == null ? defaultTime : section.getString("time", defaultTime));
		} catch (RuntimeException e) {
			time = LocalTime.parse(defaultTime);
		}
		return new Weekly(day, time, zone);
	}

	/** The next one strictly after {@code now} (epoch seconds). */
	long next(long now) {
		ZonedDateTime at = ZonedDateTime.ofInstant(Instant.ofEpochSecond(now), zone).with(TemporalAdjusters.nextOrSame(day)).with(time);
		if (at.toEpochSecond() <= now) at = at.plusWeeks(1);
		return at.toEpochSecond();
	}

	/** The most recent one at or before {@code now}. */
	long last(long now) {
		return next(now) - 7 * 24 * 3600L;
	}

	static String when(long epoch, ZoneId zone) {
		return ZonedDateTime.ofInstant(Instant.ofEpochSecond(epoch), zone)
				.format(DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a", Locale.US)) + " Eastern";
	}
}
