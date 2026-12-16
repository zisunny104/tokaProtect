package dev.toka.protect.listener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Who is isolated: one tab-separated "uuid until by name" line each, rewritten whole on every change. */
public final class IsolationList {
    /** {@code until} in epoch milliseconds, 0 until lifted. */
    public record Entry(String name, long until, String by) {
        boolean over(long now) { return until != 0 && until <= now; }
    }

    private final Path file;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    IsolationList(Path file) throws IOException {
        this.file = file;
        if (!Files.exists(file)) return;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] parts = line.split("\t", 4);
            if (parts.length == 4) entries.put(UUID.fromString(parts[0]), new Entry(parts[3], Long.parseLong(parts[1]), parts[2]));
        }
    }

    boolean holds(UUID id, long now) {
        Entry entry = entries.get(id);
        return entry != null && !entry.over(now);
    }

    Map<UUID, Entry> active(long now) { return pick(now, false); }

    Map<UUID, Entry> expired(long now) { return pick(now, true); }

    private Map<UUID, Entry> pick(long now, boolean over) {
        var picked = new LinkedHashMap<UUID, Entry>();
        entries.forEach((id, entry) -> { if (entry.over(now) == over) picked.put(id, entry); });
        return picked;
    }

    void put(UUID id, Entry entry) throws IOException {
        var next = new LinkedHashMap<>(entries);
        next.put(id, entry);
        save(next);
    }

    void remove(UUID id) throws IOException {
        if (!entries.containsKey(id)) return;
        var next = new LinkedHashMap<>(entries);
        next.remove(id);
        save(next);
    }

    /** Memory only changes once the file has. */
    private void save(Map<UUID, Entry> next) throws IOException {
        var lines = next.entrySet().stream()
                .map(e -> String.join("\t", e.getKey().toString(), String.valueOf(e.getValue().until()), e.getValue().by(), e.getValue().name())).toList();
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path fresh = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(fresh, lines, StandardCharsets.UTF_8);
        Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        entries.clear();
        entries.putAll(next);
    }
}
