package io.github.spartan2516.seatrush;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class BenchmarkMainTest {

    @Test
    void parsesOptions() {
        assertThat(BenchmarkMain.parse(new String[] {"--rounds", "3", "--out", "x"}))
                .containsEntry("--rounds", "3")
                .containsEntry("--out", "x");
    }

    @Test
    void rejectsUnknownAndIncompleteOptions() {
        assertThatIllegalArgumentException().isThrownBy(() -> BenchmarkMain.parse(new String[] {"--nope", "1"}));
        assertThatIllegalArgumentException().isThrownBy(() -> BenchmarkMain.parse(new String[] {"--rounds"}));
    }
}
