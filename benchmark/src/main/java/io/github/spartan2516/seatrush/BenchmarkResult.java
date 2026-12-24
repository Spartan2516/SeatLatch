package io.github.spartan2516.seatrush;

import java.util.List;
import java.util.Map;

/** Everything the report shows. Every number is measured or read from the database during the run. */
record BenchmarkResult(
        String measuredAt,
        Setup setup,
        Map<String, String> environment,
        Strategy unsafe,
        Strategy safe,
        RetryCheck retries,
        RollbackCheck rollback) {

    record Setup(int students, int instances, int capacity, int warmupRounds, int measuredRounds,
                 int poolSizePerInstance) {
    }

    record Strategy(
            int oversoldRounds,
            long seatsOversold,
            long maxEnrollmentsPerRound,
            long unexpectedResponses,
            double medianThroughputPerSecond,
            Latency latencyMs,
            List<Round> rounds) {
    }

    record Latency(int samples, double mean, double p50, double p95, double p99, double max, List<Double> percentiles) {

        static Latency of(Statistics statistics, int samples) {
            return new Latency(samples, statistics.mean(), statistics.percentile(50), statistics.percentile(95),
                    statistics.percentile(99), statistics.max(), statistics.curve());
        }
    }

    /** @param enrollmentsInDatabase counted with SQL after the burst, independently of the HTTP responses */
    record Round(int round, long accepted, long rejected, long unexpected, long enrollmentsInDatabase,
                 double wallMs, double throughputPerSecond, Map<String, Long> requestsByInstance) {
    }

    record RetryCheck(int retries, int replayed, long extraSeatsConsumed) {
    }

    record RollbackCheck(int httpStatus, long seatsTakenAfter, long enrollmentsAfter, long idempotencyRecordsAfter) {
    }

    boolean safeStrategyIsConsistent() {
        return safe.oversoldRounds() == 0
                && safe.unexpectedResponses() == 0
                && safe.rounds().stream().allMatch(r -> r.accepted() == 1 && r.enrollmentsInDatabase() == 1)
                && retries.replayed() == retries.retries()
                && retries.extraSeatsConsumed() == 0
                && rollback.seatsTakenAfter() == 0
                && rollback.enrollmentsAfter() == 0
                && rollback.idempotencyRecordsAfter() == 0;
    }
}
