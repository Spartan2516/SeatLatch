package io.github.spartan2516.seatrush;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StatisticsTest {

    @Test
    void usesNearestRankPercentiles() {
        Statistics statistics = new Statistics(IntStream.rangeClosed(1, 200).mapToObj(i -> (double) i).toList());

        assertThat(statistics.percentile(50)).isEqualTo(100);
        assertThat(statistics.percentile(95)).isEqualTo(190);
        assertThat(statistics.percentile(99)).isEqualTo(198);
        assertThat(statistics.max()).isEqualTo(200);
        assertThat(statistics.curve()).hasSize(100).isSorted();
    }

    @Test
    void handlesUnsortedAndSingleValues() {
        assertThat(new Statistics(List.of(9.0, 1.0, 5.0)).median()).isEqualTo(5);
        assertThat(new Statistics(List.of(4.0, 1.0, 3.0, 2.0)).median()).isEqualTo(2.5);
        assertThat(new Statistics(List.of(7.0)).percentile(1)).isEqualTo(7);
    }

    @Test
    void rejectsMeaninglessInput() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Statistics(List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> new Statistics(List.of(1.0)).percentile(0));
    }
}
