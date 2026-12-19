package dev.toka.protect.listener;

import java.util.UUID;
import java.util.function.Supplier;

final class IsolationJoinNotice {
    record Recipient(UUID id, boolean administrator, Runnable send) {}

    private IsolationJoinNotice() {}

    static void announce(IsolationList list, UUID joining, long now, Runnable console,
                         Supplier<? extends Iterable<Recipient>> audience) {
        if (!list.holds(joining, now)) return;
        console.run();
        for (Recipient recipient : audience.get()) {
            if (recipient.administrator() && !joining.equals(recipient.id())) recipient.send().run();
        }
    }
}
