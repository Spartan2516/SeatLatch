package io.github.spartan2516.seatrush.lab;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Proves the race in the unsafe implementation without relying on lucky timing. A barrier keeps two
 * transactions between "is there a seat?" and "take the seat" until both have seen the seat as free.
 */
class UnsafeEnrollmentIT {

    private static EmbeddedPostgres server;
    private static DataSource dataSource;
    private static JdbcClient jdbc;

    @BeforeAll
    static void startIsolatedDatabase() throws Exception {
        server = EmbeddedPostgres.start();
        dataSource = server.getPostgresDatabase();
        jdbc = JdbcClient.create(dataSource);
        try (var script = UnsafeEnrollmentIT.class.getResourceAsStream("/unsafe-lab.sql")) {
            jdbc.sql(new String(script.readAllBytes(), StandardCharsets.UTF_8)).update();
        }
    }

    @AfterAll
    static void stopIsolatedDatabase() throws Exception {
        server.close();
    }

    @Test
    void checkThenActSellsTheSameSeatTwice() throws Exception {
        jdbc.sql("INSERT INTO unsafe_lab.courses VALUES (1, 1)").update();
        CyclicBarrier bothSawAFreeSeat = new CyclicBarrier(2);
        UnsafeEnrollmentService service = new UnsafeEnrollmentService(jdbc, () -> await(bothSawAFreeSeat));
        TransactionTemplate transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));

        List<Callable<Boolean>> requests = List.of(
                () -> transaction.execute(status -> service.enroll(1, 101)),
                () -> transaction.execute(status -> service.enroll(1, 102)));
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (Future<Boolean> result : executor.invokeAll(requests)) {
                assertThat(result.get()).as("both students are told they got the seat").isTrue();
            }
        }

        assertThat(jdbc.sql("SELECT count(*) FROM unsafe_lab.enrollments WHERE course_id = 1")
                .query(Integer.class).single()).as("two enrollments exist for one seat").isEqualTo(2);
    }

    @Test
    void theSameCodeLooksCorrectWhenRequestsDoNotOverlap() {
        jdbc.sql("INSERT INTO unsafe_lab.courses VALUES (2, 1)").update();
        UnsafeEnrollmentService service = new UnsafeEnrollmentService(jdbc);

        assertThat(service.enroll(2, 101)).isTrue();
        assertThat(service.enroll(2, 102)).isFalse();
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }
}
