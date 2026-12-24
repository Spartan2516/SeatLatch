package io.github.spartan2516.seatlatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.spartan2516.seatlatch.support.ApiClient.Response;
import io.github.spartan2516.seatlatch.support.ApiIntegrationTest;
import io.github.spartan2516.seatlatch.support.TestDatabase;
import java.sql.Connection;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

class TransactionIT extends ApiIntegrationTest {

    /** The seat counter is incremented before the insert, so only a rollback can restore it. */
    @Test
    void anUnknownStudentFailsTheInsertAndRollsBackTheSeat() {
        long course = api.createCourse(1);

        Response response = api.enroll(course, 999_999_999, "unknown-student-" + course);

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.code()).isEqualTo("STUDENT_NOT_FOUND");
        assertNothingCommitted(course);
    }

    @Test
    void anUnexpectedInsertFailureRollsBackEverythingAndTheSameKeyCanBeRetried() {
        long course = api.createCourse(1);
        long student = api.createStudent();
        String key = "broken-insert-" + course;
        TestDatabase.execute("""
                CREATE FUNCTION fail_insert() RETURNS trigger LANGUAGE plpgsql AS
                $$ BEGIN RAISE EXCEPTION 'injected insert failure'; END $$
                """);
        TestDatabase.execute("""
                CREATE TRIGGER fail_insert AFTER INSERT ON enrollments
                FOR EACH ROW WHEN (NEW.course_id = %d) EXECUTE FUNCTION fail_insert()
                """.formatted(course));
        try {
            Response failed = api.enroll(course, student, key);

            assertThat(failed.status()).isEqualTo(500);
            assertThat(failed.raw().body()).doesNotContain("injected insert failure");
            assertNothingCommitted(course);
        } finally {
            TestDatabase.execute("DROP TRIGGER fail_insert ON enrollments");
            TestDatabase.execute("DROP FUNCTION fail_insert()");
        }

        assertThat(api.enroll(course, student, key).status()).isEqualTo(201);
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
    }

    @Test
    void aLockThatIsHeldTooLongProducesARetryableError() throws Exception {
        long course = api.createCourse(1);
        long student = api.createStudent();
        String key = "lock-timeout-" + course;
        try (Connection blocker = TestDatabase.connect(); Statement statement = blocker.createStatement()) {
            blocker.setAutoCommit(false);
            statement.execute("SELECT 1 FROM courses WHERE id = " + course + " FOR UPDATE");

            Response blocked = api.enroll(course, student, key);

            assertThat(blocked.status()).isEqualTo(503);
            assertThat(blocked.raw().headers().firstValue("Retry-After")).contains("1");
            blocker.rollback();
        }
        assertThat(api.enroll(course, student, key).status()).isEqualTo(201);
    }

    @Test
    void theDatabaseItselfRefusesAnOversoldCounter() {
        long course = api.createCourse(1);

        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> TestDatabase.execute("UPDATE courses SET seats_taken = 2 WHERE id = " + course))
                .withMessageContaining("ck_courses_seats_taken");
    }

    private static void assertNothingCommitted(long course) {
        assertThat(TestDatabase.seatsTaken(course)).isZero();
        assertThat(TestDatabase.enrollments(course)).isZero();
        assertThat(TestDatabase.queryLong("SELECT count(*) FROM idempotency_records WHERE course_id = " + course))
                .isZero();
    }
}
