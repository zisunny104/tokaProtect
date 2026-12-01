package dev.toka.protect.rollback;

import dev.toka.protect.log.Action;
import dev.toka.protect.log.LogStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The entity side of a rollback. Per spot and kind: what was there before the window comes back (replacing what is there
 * now), and what was only put there during the window goes.
 */
public final class EntityPlan {
    private EntityPlan() {}

    /** @param restore the saved entity to bring back, or null when the entity at the spot is to be removed */
    public record Entry(String world, int x, int y, int z, int type, byte[] restore) {}

    public static List<Entry> build(List<LogStore.Row> oldestFirst) {
        record Span(LogStore.Row first, LogStore.Row last) {}
        Map<String, Span> spans = new LinkedHashMap<>();
        for (LogStore.Row row : oldestFirst) {
            if (!row.action().entity()) continue;
            String key = row.world() + ':' + row.x() + ':' + row.y() + ':' + row.z() + ':' + row.block();
            Span known = spans.get(key);
            spans.put(key, known == null ? new Span(row, row) : new Span(known.first(), row));
        }
        List<Entry> entries = new ArrayList<>();
        for (Span span : spans.values()) {
            LogStore.Row first = span.first();
            boolean wasThere = first.action() != Action.ENTITY_ADD;
            // Put there and taken away again inside the window: nothing to do.
            if (!wasThere && span.last().action() == Action.ENTITY_REMOVE) continue;
            if (wasThere && first.prevNbt() == null) continue;
            entries.add(new Entry(first.world(), first.x(), first.y(), first.z(), first.block(), wasThere ? first.prevNbt() : null));
        }
        return entries;
    }
}
