package io.github.spartan2516.seatrush;

import io.github.spartan2516.seatrush.BenchmarkResult.Latency;
import io.github.spartan2516.seatrush.BenchmarkResult.RetryCheck;
import io.github.spartan2516.seatrush.BenchmarkResult.RollbackCheck;
import io.github.spartan2516.seatrush.BenchmarkResult.Round;
import io.github.spartan2516.seatrush.BenchmarkResult.Setup;
import io.github.spartan2516.seatrush.BenchmarkResult.Strategy;
import io.github.spartan2516.seatrush.LoadClient.Burst;
import io.github.spartan2516.seatrush.LoadClient.Sample;
import io.github.spartan2516.seatrush.Recording.Rush;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/** Runs the same last-seat rush against the unsafe and the safe endpoint, in alternating rounds. */
final class SeatRushBenchmark {

    static final int STUDENTS = 100;
    private static final int CAPACITY = 1;
    private static final int POOL_SIZE = 10;

    private final int warmupRounds;
    private final int measuredRounds;
    private final Path logDirectory;
    private final LoadClient client = new LoadClient();

    private final List<Round> unsafeRounds = new ArrayList<>();
    private final List<Round> safeRounds = new ArrayList<>();
    private final List<Double> unsafeLatencies = new ArrayList<>();
    private final List<Double> safeLatencies = new ArrayList<>();
    private final List<Rush> unsafeRushes = new ArrayList<>();
    private final List<Rush> safeRushes = new ArrayList<>();
    private int retries;
    private int replayed;
    private long extraSeats;

    SeatRushBenchmark(int warmupRounds, int measuredRounds, Path logDirectory) {
        this.warmupRounds = warmupRounds;
        this.measuredRounds = measuredRounds;
        this.logDirectory = logDirectory;
    }

    BenchmarkResult run(String machine) throws IOException, SQLException, InterruptedException, ExecutionException {
        try (LabDatabase database = LabDatabase.start();
             AppInstance one = AppInstance.start("one", database.url(), POOL_SIZE, logDirectory);
             AppInstance two = AppInstance.start("two", database.url(), POOL_SIZE, logDirectory)) {
            one.awaitReady(client, Duration.ofSeconds(60));
            two.awaitReady(client, Duration.ofSeconds(60));
            List<String> targets = List.of(one.baseUrl(), two.baseUrl());
            List<Long> students = database.createStudents(STUDENTS);

            for (int i = 1 - warmupRounds; i <= measuredRounds; i++) {
                // Alternate which strategy goes first, so neither always benefits from the other's warm caches.
                if (i % 2 == 0) {
                    unsafeRound(i, database, targets, students);
                    safeRound(i, database, targets, students);
                } else {
                    safeRound(i, database, targets, students);
                    unsafeRound(i, database, targets, students);
                }
            }
            RollbackCheck rollback = checkRollback(database, targets.getFirst());
            return new BenchmarkResult(
                    Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                    new Setup(STUDENTS, targets.size(), CAPACITY, warmupRounds, measuredRounds, POOL_SIZE),
                    environment(machine, database),
                    summarize(unsafeRounds, unsafeLatencies),
                    summarize(safeRounds, safeLatencies),
                    new RetryCheck(retries, replayed, extraSeats),
                    rollback);
        }
    }

    /** Every request of the measured rounds. Call this after {@link #run(String)}. */
    Recording recording(BenchmarkResult result) {
        return new Recording(result.measuredAt(), result.environment().get("machine"), CAPACITY,
                List.copyOf(unsafeRushes), List.copyOf(safeRushes));
    }

    private void unsafeRound(int number, LabDatabase database, List<String> targets, List<Long> students)
            throws SQLException, InterruptedException, ExecutionException {
        long course = 1_000_000L + number;
        database.createUnsafeCourse(course, CAPACITY);
        List<HttpRequest> requests = new ArrayList<>();
        for (int i = 0; i < students.size(); i++) {
            requests.add(LoadClient.enrollUnsafely(targets.get(i % targets.size()), course, students.get(i)));
        }
        Burst burst = client.burst(requests);
        if (number > 0) {
            long enrolled = database.count("unsafe_lab.enrollments", course);
            unsafeRounds.add(round(number, burst, enrolled));
            unsafeRushes.add(Rush.of(number, burst, enrolled));
            burst.samples().forEach(sample -> unsafeLatencies.add(sample.latencyMs()));
        }
    }

    private void safeRound(int number, LabDatabase database, List<String> targets, List<Long> students)
            throws SQLException, IOException, InterruptedException, ExecutionException {
        long course = database.createCourse("RUSH-" + (number + warmupRounds), CAPACITY);
        List<HttpRequest> requests = new ArrayList<>();
        for (int i = 0; i < students.size(); i++) {
            requests.add(LoadClient.enroll(targets.get(i % targets.size()), course, students.get(i), key(course, i)));
        }
        Burst burst = client.burst(requests);
        long enrolled = database.count("enrollments", course);
        if (enrolled != database.seatsTaken(course)) {
            throw new IllegalStateException("The seat counter disagrees with the enrollment rows");
        }
        if (number > 0) {
            safeRounds.add(round(number, burst, enrolled));
            safeRushes.add(Rush.of(number, burst, enrolled));
            burst.samples().forEach(sample -> safeLatencies.add(sample.latencyMs()));
            retryWinners(database, targets, students, course, burst, enrolled);
        }
    }

    /** Sends each successful request again, this time to the other instance. */
    private void retryWinners(LabDatabase database, List<String> targets, List<Long> students, long course,
                              Burst burst, long enrolledBefore) throws SQLException, IOException, InterruptedException {
        for (int i = 0; i < burst.samples().size(); i++) {
            Sample original = burst.samples().get(i);
            if (original.status() == 201) {
                Sample retry = client.send(LoadClient.enroll(
                        targets.get((i + 1) % targets.size()), course, students.get(i), key(course, i)));
                retries++;
                if (retry.status() == 200 && retry.body().equals(original.body())) {
                    replayed++;
                }
            }
        }
        extraSeats += database.count("enrollments", course) - enrolledBefore;
    }

    /** An unknown student violates a foreign key after the seat counter has already been incremented. */
    private RollbackCheck checkRollback(LabDatabase database, String target)
            throws SQLException, IOException, InterruptedException {
        long course = database.createCourse("ROLLBACK", CAPACITY);
        Sample response = client.send(LoadClient.enroll(target, course, Long.MAX_VALUE, "rollback-check"));
        return new RollbackCheck(response.status(), database.seatsTaken(course),
                database.count("enrollments", course), database.count("idempotency_records", course));
    }

    private static String key(long course, int index) {
        return "rush-" + course + "-" + index;
    }

    private static Round round(int number, Burst burst, long enrollmentsInDatabase) {
        long accepted = burst.count(201);
        long rejected = burst.count(409);
        Map<String, Long> byInstance = burst.samples().stream()
                .collect(Collectors.groupingBy(Sample::instance, TreeMap::new, Collectors.counting()));
        return new Round(number, accepted, rejected, burst.samples().size() - accepted - rejected,
                enrollmentsInDatabase, burst.wallMs(), burst.throughput(), byInstance);
    }

    private static Strategy summarize(List<Round> rounds, List<Double> latencies) {
        List<Long> oversold = rounds.stream()
                .map(round -> round.enrollmentsInDatabase() - CAPACITY)
                .filter(extra -> extra > 0)
                .toList();
        return new Strategy(
                oversold.size(),
                oversold.stream().mapToLong(Long::longValue).sum(),
                rounds.stream().mapToLong(Round::enrollmentsInDatabase).max().orElseThrow(),
                rounds.stream().mapToLong(Round::unexpected).sum(),
                new Statistics(rounds.stream().map(Round::throughputPerSecond).toList()).median(),
                Latency.of(new Statistics(latencies), latencies.size()),
                List.copyOf(rounds));
    }

    private static Map<String, String> environment(String machine, LabDatabase database) throws SQLException {
        Map<String, String> environment = new LinkedHashMap<>();
        environment.put("machine", machine);
        environment.put("os", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
        environment.put("logicalProcessors", Integer.toString(Runtime.getRuntime().availableProcessors()));
        environment.put("java", System.getProperty("java.vm.name") + " " + Runtime.version());
        environment.put("postgresql", database.show("server_version"));
        environment.put("isolation", database.show("default_transaction_isolation"));
        environment.put("fsync", database.show("fsync"));
        environment.put("synchronousCommit", database.show("synchronous_commit"));
        return environment;
    }
}
