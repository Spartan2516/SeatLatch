package io.github.spartan2516.seatlatch.persistence;

import io.github.spartan2516.seatlatch.domain.Enrollment;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IdempotencyRepository {

    private final JdbcClient jdbc;

    public IdempotencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Claims the key for the current transaction. If another transaction is using the same key,
     * PostgreSQL makes this insert wait for it: a commit there returns false here, and a rollback
     * there lets this claim succeed.
     *
     * @return false when an earlier request with this key has already committed
     */
    public boolean claim(String key, long courseId, long studentId) {
        return jdbc.sql("""
                        INSERT INTO idempotency_records (idempotency_key, course_id, student_id)
                        VALUES (?, ?, ?)
                        ON CONFLICT (idempotency_key) DO NOTHING
                        """)
                .params(key, courseId, studentId)
                .update() == 1;
    }

    /** Stores the outcome in the same transaction that created the enrollment. */
    public void complete(String key, Enrollment enrollment) {
        jdbc.sql("UPDATE idempotency_records SET enrollment_id = ?, enrolled_at = ? WHERE idempotency_key = ?")
                .params(enrollment.id(), enrollment.enrolledAt().atOffset(ZoneOffset.UTC), key)
                .update();
    }

    public Enrollment findCompleted(String key) {
        return jdbc.sql("""
                        SELECT enrollment_id, course_id, student_id, enrolled_at
                        FROM idempotency_records
                        WHERE idempotency_key = ?
                        """)
                .param(key)
                .query((rs, row) -> new Enrollment(
                        rs.getLong("enrollment_id"),
                        rs.getLong("course_id"),
                        rs.getLong("student_id"),
                        rs.getObject("enrolled_at", OffsetDateTime.class).toInstant()))
                .single();
    }
}
