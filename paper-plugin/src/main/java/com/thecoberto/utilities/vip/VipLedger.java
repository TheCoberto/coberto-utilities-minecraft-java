package com.thecoberto.utilities.vip;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

final class VipLedger {
	record Entry(String source, Instant earnedAt, UUID minecraft, boolean delivered) {}

	private final Path file;
	private Map<String, Entry> entries;

	VipLedger(Path file) throws IOException {
		this.file = file;
		entries = read(file);
	}

	Entry get(String discord) {
		return entries.get(discord);
	}

	int size() {
		return entries.size();
	}

	void earn(String discord, String source) throws IOException {
		if (!discord.matches("[0-9]{17,20}")) throw new IllegalArgumentException("Invalid Discord ID");
		if (entries.containsKey(discord)) return;
		put(discord, new Entry(source, Instant.now(), null, false));
	}

	boolean canBind(String discord, UUID minecraft) {
		return entries.entrySet().stream().noneMatch(row ->
				!row.getKey().equals(discord) && minecraft.equals(row.getValue().minecraft()));
	}

	void bind(String discord, UUID minecraft) throws IOException {
		Entry old = require(discord);
		if (old.minecraft() != null && !old.minecraft().equals(minecraft))
			throw new IllegalStateException("Entitlement already bound to another Minecraft account");
		if (!canBind(discord, minecraft))
			throw new IllegalStateException("Minecraft account already bound to another Discord entitlement");
		if (old.minecraft() == null) put(discord, new Entry(old.source(), old.earnedAt(), minecraft, false));
	}

	void delivered(String discord) throws IOException {
		Entry old = require(discord);
		if (old.minecraft() == null) throw new IllegalStateException("Cannot deliver an unbound entitlement");
		if (!old.delivered()) put(discord, new Entry(old.source(), old.earnedAt(), old.minecraft(), true));
	}

	void transfer(String discord, UUID minecraft) throws IOException {
		Entry old = require(discord);
		if (!canBind(discord, minecraft))
			throw new IllegalStateException("Minecraft account already bound to another Discord entitlement");
		put(discord, new Entry(old.source(), old.earnedAt(), minecraft, false));
	}

	private Entry require(String discord) {
		Entry entry = entries.get(discord);
		if (entry == null) throw new IllegalStateException("No entitlement for " + discord);
		return entry;
	}

	private void put(String discord, Entry entry) throws IOException {
		Map<String, Entry> next = new HashMap<>(entries);
		next.put(discord, entry);
		Properties data = new Properties();
		data.setProperty("schema", "1");
		next.forEach((id, row) -> {
			data.setProperty(id + ".source", row.source());
			data.setProperty(id + ".earned", row.earnedAt().toString());
			data.setProperty(id + ".minecraft", row.minecraft() == null ? "" : row.minecraft().toString());
			data.setProperty(id + ".delivered", Boolean.toString(row.delivered()));
		});
		StringWriter text = new StringWriter();
		data.store(text, "Permanent VIP entitlements - back up; do not delete or edit while running");
		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			ByteBuffer bytes = StandardCharsets.UTF_8.encode(text.toString());
			while (bytes.hasRemaining()) channel.write(bytes);
			channel.force(true);
		}
		Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		// Never advance memory before the binding is durable.
		entries = next;
	}

	private static Map<String, Entry> read(Path file) throws IOException {
		String text;
		try {
			text = Files.readString(file);
		} catch (NoSuchFileException e) {
			return new HashMap<>();
		}
		try {
			Properties data = new Properties();
			data.load(new StringReader(text));
			if (!"1".equals(data.getProperty("schema"))) throw new IllegalArgumentException("Unsupported schema");
			Map<String, Entry> result = new HashMap<>();
			for (String key : data.stringPropertyNames()) {
				if (key.equals("schema")) continue;
				if (!key.matches("[0-9]{17,20}\\.(source|earned|minecraft|delivered)"))
					throw new IllegalArgumentException("Unknown ledger field");
				String id = key.substring(0, key.indexOf('.'));
				if (result.containsKey(id)) continue;
				String source = data.getProperty(id + ".source");
				String earned = data.getProperty(id + ".earned");
				String minecraft = data.getProperty(id + ".minecraft");
				String delivered = data.getProperty(id + ".delivered");
				if (source == null || source.isBlank() || earned == null || minecraft == null
						|| delivered == null || !Set.of("true", "false").contains(delivered))
					throw new IllegalArgumentException("Incomplete entitlement");
				UUID uuid = minecraft.isEmpty() ? null : UUID.fromString(minecraft);
				if (uuid == null && delivered.equals("true")) throw new IllegalArgumentException("Unbound delivery");
				if (uuid != null && result.values().stream().anyMatch(row -> uuid.equals(row.minecraft())))
					throw new IllegalArgumentException("Duplicate Minecraft binding");
				result.put(id, new Entry(source, Instant.parse(earned), uuid, Boolean.parseBoolean(delivered)));
			}
			return result;
		} catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
			throw new IOException("Invalid VIP ledger; restore a verified backup before granting VIP", e);
		}
	}
}
