package dev.toka.protect.listener;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.util.UUID;
import org.junit.Test;

public class IsolationListTest {
    @Test public void survivesAReloadExpiresAndCanBeLifted() throws Exception {
        var file = Files.createTempDirectory("isolated").resolve("isolated.txt");
        UUID lasting = UUID.randomUUID(), timed = UUID.randomUUID();
        var list = new IsolationList(file);
        list.put(lasting, new IsolationList.Entry("Some Name", 0, "Admin"));
        list.put(timed, new IsolationList.Entry("Other", 1000, "Admin"));
        var read = new IsolationList(file);
        assertTrue(read.holds(lasting, Long.MAX_VALUE));
        assertTrue(read.holds(timed, 999));
        assertFalse(read.holds(timed, 1000));
        assertEquals("Other", read.expired(1000).get(timed).name());
        assertEquals("Some Name", read.active(1000).get(lasting).name());
        read.remove(lasting);
        assertFalse(new IsolationList(file).holds(lasting, 0));
    }
}
