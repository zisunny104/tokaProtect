package dev.toka.protect.listener;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class IsolationJoinNoticeTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void activePlayerNotifiesConsoleAndOnlyOtherAdministratorsOnEveryJoin() throws Exception {
        var list = new IsolationList(folder.getRoot().toPath().resolve("isolated.txt"));
        UUID player = UUID.randomUUID();
        list.put(player, new IsolationList.Entry("BeforeRename", 0, "Admin"));
        var console = new AtomicInteger();
        var admin = new AtomicInteger();
        var ordinary = new AtomicInteger();
        var self = new AtomicInteger();
        var audience = List.of(
                new IsolationJoinNotice.Recipient(UUID.randomUUID(), true, admin::incrementAndGet),
                new IsolationJoinNotice.Recipient(UUID.randomUUID(), false, ordinary::incrementAndGet),
                new IsolationJoinNotice.Recipient(player, true, self::incrementAndGet));
        for (int join = 0; join < 2; join++)
            IsolationJoinNotice.announce(list, player, 1000, console::incrementAndGet, () -> audience);
        assertEquals(2, console.get());
        assertEquals(2, admin.get());
        assertEquals(0, ordinary.get());
        assertEquals(0, self.get());
    }

    @Test public void expiredLiftedAndUnlistedPlayersDoNotNotifyOrEvaluateAudience() throws Exception {
        var list = new IsolationList(folder.getRoot().toPath().resolve("isolated.txt"));
        UUID expired = UUID.randomUUID(), lifted = UUID.randomUUID();
        list.put(expired, new IsolationList.Entry("Expired", 1000, "Admin"));
        list.put(lifted, new IsolationList.Entry("Lifted", 0, "Admin"));
        list.remove(lifted);
        for (UUID player : List.of(expired, lifted, UUID.randomUUID()))
            IsolationJoinNotice.announce(list, player, 1000, () -> fail("Unexpected console notice"),
                    () -> { throw new AssertionError("Unexpected administrator lookup"); });
    }

    @Test public void consoleIsNotifiedWhenNoAdministratorIsOnline() throws Exception {
        var list = new IsolationList(folder.getRoot().toPath().resolve("isolated.txt"));
        UUID player = UUID.randomUUID();
        list.put(player, new IsolationList.Entry("Player", 2000, "Admin"));
        var console = new AtomicInteger();
        IsolationJoinNotice.announce(list, player, 1999, console::incrementAndGet, List::of);
        assertEquals(1, console.get());
    }
    @Test public void notificationTextsIncludeTheActualPlayerAndConsoleUuidInBothLanguages() {
        for (String locale : List.of("zh-TW", "en-US")) {
            var messages = new dev.toka.i18n.Messages(getClass().getClassLoader(), folder.getRoot().toPath(),
                    locale, line -> fail(line));
            String admin = messages.text("isolate.joined", "VisibleName");
            String console = messages.text("log.isolationJoin", "VisibleName", "uuid-sample");
            assertTrue(admin.contains("VisibleName"));
            assertTrue(console.contains("VisibleName"));
            assertTrue(console.contains("uuid-sample"));
            assertFalse(console.contains("${"));
        }
    }}
