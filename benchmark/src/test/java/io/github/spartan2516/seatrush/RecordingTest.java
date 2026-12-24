package io.github.spartan2516.seatrush;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.spartan2516.seatrush.LoadClient.Burst;
import io.github.spartan2516.seatrush.LoadClient.Sample;
import io.github.spartan2516.seatrush.Recording.Request;
import io.github.spartan2516.seatrush.Recording.Rush;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecordingTest {

    @Test
    void placesEveryRequestOnTheTimelineOfItsBurst() {
        long released = 5_000_000_000L;
        Burst burst = new Burst(List.of(
                new Sample(201, "one", "{}", released + 250_000, 4.5),
                new Sample(409, "two", "{}", released + 1_000_000, 9.0)), released, 10.0);

        Rush rush = Rush.of(3, burst, 1);

        assertThat(rush.round()).isEqualTo(3);
        assertThat(rush.enrollmentsInDatabase()).isEqualTo(1);
        assertThat(rush.requests()).containsExactly(
                new Request(1, "one", 201, 0.25, 4.75),
                new Request(2, "two", 409, 1.0, 10.0));
    }
}
