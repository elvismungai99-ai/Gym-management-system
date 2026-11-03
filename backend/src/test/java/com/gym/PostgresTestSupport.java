package com.gym;

import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Provides a real PostgreSQL database for JUnit integration tests.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>If {@code TEST_DB_URL} (or system property {@code test.db.url}) is set (e.g., in GitHub Actions CI),
 *       connects to that PostgreSQL instance directly.</li>
 *   <li>Otherwise, automatically initializes and starts an ephemeral local PostgreSQL instance in
 *       {@code /tmp/apexgym-pg-test-*} using local {@code initdb}/{@code pg_ctl}/{@code createdb} binaries
 *       on a dynamically allocated port, and stops/removes it on JVM shutdown.</li>
 * </ol>
 */
public final class PostgresTestSupport {

    private static final String DEFAULT_DB_NAME = "gym_test";
    private static final String DEFAULT_USER = "postgres";

    private static volatile DbConfig activeConfig;

    private PostgresTestSupport() {
    }

    public record DbConfig(String jdbcUrl, String username, String password) {
    }

    public static synchronized DbConfig ensureStarted() {
        if (activeConfig != null) {
            return activeConfig;
        }

        String envUrl = firstNonBlank(System.getProperty("test.db.url"), System.getenv("TEST_DB_URL"));
        if (envUrl != null) {
            String user = firstNonBlank(System.getProperty("test.db.username"), System.getenv("TEST_DB_USERNAME"), DEFAULT_USER);
            String pass = firstNonBlank(System.getProperty("test.db.password"), System.getenv("TEST_DB_PASSWORD"), DEFAULT_USER);
            activeConfig = new DbConfig(envUrl, user, pass);
            return activeConfig;
        }

        activeConfig = startEphemeralPostgres();
        return activeConfig;
    }

    public static void registerProperties(DynamicPropertyRegistry registry) {
        DbConfig cfg = ensureStarted();
        registry.add("spring.datasource.url", cfg::jdbcUrl);
        registry.add("spring.datasource.username", cfg::username);
        registry.add("spring.datasource.password", cfg::password);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }

    private static DbConfig startEphemeralPostgres() {
        Path pgBinDir = findPostgresBinDir();
        String initdb = resolveBinary(pgBinDir, "initdb");
        String pgCtl = resolveBinary(pgBinDir, "pg_ctl");
        String createdb = resolveBinary(pgBinDir, "createdb");

        try {
            int port = findFreePort();
            Path baseDir = Files.createTempDirectory("apexgym-pg-test-" + UUID.randomUUID().toString().substring(0, 8));
            Path dataDir = baseDir.resolve("data");
            Path logFile = baseDir.resolve("postgres.log");

            exec(List.of(initdb, "-D", dataDir.toString(), "-U", DEFAULT_USER, "--auth=trust", "--no-sync", "--encoding=UTF8", "--locale=C"));

            String pgOptions = String.format("-k %s -h 127.0.0.1 -p %d -F", baseDir, port);
            exec(List.of(pgCtl, "-D", dataDir.toString(), "-l", logFile.toString(), "-w", "-o", pgOptions, "start"));

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    exec(List.of(pgCtl, "-D", dataDir.toString(), "-m", "immediate", "-w", "stop"));
                } catch (Exception ignored) {
                }
                deleteRecursively(baseDir);
            }, "apexgym-pg-test-shutdown"));

            exec(List.of(createdb, "-h", "127.0.0.1", "-p", String.valueOf(port), "-U", DEFAULT_USER, DEFAULT_DB_NAME));

            String jdbcUrl = "jdbc:postgresql://127.0.0.1:" + port + "/" + DEFAULT_DB_NAME;
            return new DbConfig(jdbcUrl, DEFAULT_USER, "");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to start ephemeral PostgreSQL instance for integration tests: " + e.getMessage(), e);
        }
    }

    private static Path findPostgresBinDir() {
        Path usrLibPg = Path.of("/usr/lib/postgresql");
        if (Files.isDirectory(usrLibPg)) {
            try (Stream<Path> dirs = Files.list(usrLibPg)) {
                return dirs
                        .filter(Files::isDirectory)
                        .sorted(Comparator.comparing(Path::getFileName).reversed())
                        .map(d -> d.resolve("bin"))
                        .filter(b -> Files.isExecutable(b.resolve("initdb")) && Files.isExecutable(b.resolve("pg_ctl")))
                        .findFirst()
                        .orElse(null);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static String resolveBinary(Path binDir, String name) {
        if (binDir != null) {
            Path candidate = binDir.resolve(name);
            if (Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return name;
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void exec(List<String> command) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process process = pb.start();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append('\n');
            }
        }
        int exit = process.waitFor();
        if (exit != 0) {
            throw new IllegalStateException("Command " + String.join(" ", command) + " exited with code " + exit + ":\n" + output);
        }
    }

    private static void deleteRecursively(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder())
                    .map(Path::toFile)
                    .forEach(File::delete);
        } catch (IOException ignored) {
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}

