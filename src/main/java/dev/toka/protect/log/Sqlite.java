package dev.toka.protect.log;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;
import java.util.HexFormat;
import java.util.Arrays;
import java.security.MessageDigest;
import java.nio.file.LinkOption;
import java.io.IOException;

/**
 * Opens SQLite connections. The log is far too big for the document store, so it has a real table. The driver is kept
 * in its own class loader (when the jar carries one) so it cannot clash with another plugin's copy.
 */
final class Sqlite {
    private static final Driver DRIVER = load();

    private Sqlite() {}

    private static Driver load() {
        try {
            URL resource = Sqlite.class.getResource("/META-INF/toka/sqlite-jdbc.jar");
            if (resource == null) return (Driver) Class.forName("org.sqlite.JDBC", true, Sqlite.class.getClassLoader()).getDeclaredConstructor().newInstance();
            Path jar;
            try (InputStream input = resource.openStream()) {
                jar = sharedJar(Path.of(System.getProperty("java.io.tmpdir")), input.readAllBytes());
            }
            var loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
            return (Driver) Class.forName("org.sqlite.JDBC", true, loader).getDeclaredConstructor().newInstance();
        } catch (Exception error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    /**
     * One jar per driver content, shared by every plugin and every start. Falls back to a private temporary jar when the
     * shared name cannot be trusted or replaced.
     */
    static Path sharedJar(Path directory, byte[] content) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content), 0, 16);
        Path shared = directory.resolve("toka-sqlite-" + hash + ".jar");
        Path own = Files.createTempFile(directory, "toka-sqlite-", ".tmp");
        if (Files.isRegularFile(shared, LinkOption.NOFOLLOW_LINKS)
                && Files.getOwner(shared, LinkOption.NOFOLLOW_LINKS).equals(Files.getOwner(own))
                && Arrays.equals(Files.readAllBytes(shared), content)) {
            Files.delete(own);
            return shared;
        }
        Files.write(own, content);
        try {
            Files.move(own, shared, StandardCopyOption.ATOMIC_MOVE);
            return shared;
        } catch (IOException blocked) {
            own.toFile().deleteOnExit();
            return own;
        }
    }
    static Connection open(Path file) throws SQLException {
        return DRIVER.connect("jdbc:sqlite:" + file, new Properties());
    }
}
