package io.github.spartan2516.seatrush;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

public final class BenchmarkMain {

    private static final Set<String> OPTIONS = Set.of("--out", "--rounds", "--warmup", "--machine", "--targets");

    private static final String USAGE = """
            Usage:
              java -jar seatlatch-benchmark.jar [--rounds 30] [--warmup 20] [--out DIR] [--machine TEXT]
                  Starts a temporary PostgreSQL server and two application processes, then writes a report.
              java -jar seatlatch-benchmark.jar --targets http://localhost:8081,http://localhost:8082
                  Runs one last-seat rush against instances that are already running.
            """;

    private BenchmarkMain() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options;
        int rounds;
        int warmup;
        try {
            options = parse(args);
            rounds = atLeast(1, options.getOrDefault("--rounds", "30"));
            warmup = atLeast(0, options.getOrDefault("--warmup", "20"));
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.print(USAGE);
            System.exit(2);
            return;
        }
        // The embedded server logs its whole startup sequence at INFO.
        ((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).setLevel(Level.WARN);
        boolean consistent = options.containsKey("--targets")
                ? new DeploymentCheck(List.of(options.get("--targets").split(","))).run()
                : benchmark(Path.of(options.getOrDefault("--out", "benchmark/target/results")), rounds, warmup,
                        options.getOrDefault("--machine", "not specified"));
        System.out.println(consistent ? "PASS: exactly one student got the seat."
                : "FAIL: the consistency checks did not hold.");
        System.exit(consistent ? 0 : 1);
    }

    private static boolean benchmark(Path out, int rounds, int warmup, String machine) throws Exception {
        SeatRushBenchmark benchmark = new SeatRushBenchmark(warmup, rounds, out.resolve("logs"));
        BenchmarkResult result = benchmark.run(machine);
        Files.createDirectories(out);
        JsonMapper json = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
        Files.writeString(out.resolve("benchmark.json"), json.writeValueAsString(result) + "\n");
        Files.writeString(out.resolve("recording.json"),
                JsonMapper.shared().writeValueAsString(benchmark.recording(result)) + "\n");
        Files.writeString(out.resolve("report.html"), ReportWriter.render(result));
        print("Unsafe", result.unsafe());
        print("Safe", result.safe());
        System.out.printf("Retries replayed: %d of %d, extra seats consumed: %d%n", result.retries().replayed(),
                result.retries().retries(), result.retries().extraSeatsConsumed());
        System.out.println("Report: " + out.resolve("report.html"));
        return result.safeStrategyIsConsistent();
    }

    private static void print(String name, BenchmarkResult.Strategy strategy) {
        System.out.printf("%-6s oversold rounds: %d of %d, worst round: %d enrollments for 1 seat, "
                        + "p50 %.1f ms, p95 %.1f ms, p99 %.1f ms, median %.0f requests/s%n",
                name, strategy.oversoldRounds(), strategy.rounds().size(), strategy.maxEnrollmentsPerRound(),
                strategy.latencyMs().p50(), strategy.latencyMs().p95(), strategy.latencyMs().p99(),
                strategy.medianThroughputPerSecond());
    }

    static Map<String, String> parse(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!OPTIONS.contains(args[i])) {
                throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
            if (i + 1 == args.length) {
                throw new IllegalArgumentException("Missing value for " + args[i]);
            }
            options.put(args[i], args[i + 1]);
        }
        return options;
    }

    private static int atLeast(int minimum, String value) {
        int number = Integer.parseInt(value);
        if (number < minimum) {
            throw new IllegalArgumentException("Expected a number of at least " + minimum + " but got " + value);
        }
        return number;
    }
}
