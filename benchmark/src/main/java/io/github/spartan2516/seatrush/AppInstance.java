package io.github.spartan2516.seatrush;

import io.github.spartan2516.seatrush.lab.LabServer;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** One application instance running in its own operating system process. */
final class AppInstance implements AutoCloseable {

    private final Process process;
    private final String baseUrl;

    private AppInstance(Process process, String baseUrl) {
        this.process = process;
        this.baseUrl = baseUrl;
    }

    static AppInstance start(String id, String databaseUrl, int poolSize, Path logDirectory) throws IOException {
        Files.createDirectories(logDirectory);
        int port = freePort();
        ProcessBuilder builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"),
                LabServer.class.getName(),
                "--server.port=" + port,
                "--server.address=127.0.0.1",
                "--seatlatch.instance-id=" + id,
                "--spring.datasource.url=" + databaseUrl,
                "--spring.datasource.username=postgres",
                "--spring.datasource.hikari.maximum-pool-size=" + poolSize);
        Process process = builder.redirectErrorStream(true)
                .redirectOutput(logDirectory.resolve("instance-" + id + ".log").toFile())
                .start();
        return new AppInstance(process, "http://127.0.0.1:" + port);
    }

    void awaitReady(LoadClient client, Duration limit) throws InterruptedException {
        long deadline = System.nanoTime() + limit.toNanos();
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                throw new IllegalStateException("An application instance exited early. See the instance logs.");
            }
            if (client.isHealthy(baseUrl)) {
                return;
            }
            Thread.sleep(200);
        }
        throw new IllegalStateException("An application instance did not become healthy in time");
    }

    String baseUrl() {
        return baseUrl;
    }

    @Override
    public void close() {
        process.destroy();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
