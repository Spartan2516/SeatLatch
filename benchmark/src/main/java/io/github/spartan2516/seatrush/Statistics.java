package io.github.spartan2516.seatrush;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;

/** Order statistics over measured values. Percentiles use the nearest-rank method, so each one is a real sample. */
final class Statistics {

    private final double[] sorted;

    Statistics(Collection<Double> values) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("At least one value is required");
        }
        sorted = values.stream().mapToDouble(Double::doubleValue).sorted().toArray();
    }

    double percentile(int percentile) {
        if (percentile < 1 || percentile > 100) {
            throw new IllegalArgumentException("Percentile must be between 1 and 100");
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.length);
        return sorted[rank - 1];
    }

    double median() {
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }

    double mean() {
        return Arrays.stream(sorted).average().orElseThrow();
    }

    double max() {
        return sorted[sorted.length - 1];
    }

    /** Percentiles 1 to 100, which is enough to draw the whole distribution. */
    List<Double> curve() {
        return IntStream.rangeClosed(1, 100).mapToObj(this::percentile).toList();
    }
}
