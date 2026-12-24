package io.github.spartan2516.seatrush.lab;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/**
 * DELIBERATELY BROKEN. Checks for a free seat and then inserts, without locking anything in
 * between. The transaction does not help: under READ COMMITTED, two transactions can both count
 * zero enrollments before either one commits.
 */
public class UnsafeEnrollmentService {

    private final JdbcClient jdbc;
    private final Runnable betweenCheckAndInsert;

    public UnsafeEnrollmentService(JdbcClient jdbc) {
        this(jdbc, () -> { });
    }

    /** The hook lets a test hold transactions inside the race window. The benchmark never uses it. */
    UnsafeEnrollmentService(JdbcClient jdbc, Runnable betweenCheckAndInsert) {
        this.jdbc = jdbc;
        this.betweenCheckAndInsert = betweenCheckAndInsert;
    }

    @Transactional
    public boolean enroll(long courseId, long studentId) {
        int capacity = jdbc.sql("SELECT capacity FROM unsafe_lab.courses WHERE id = ?")
                .param(courseId).query(Integer.class).single();
        int taken = jdbc.sql("SELECT count(*) FROM unsafe_lab.enrollments WHERE course_id = ?")
                .param(courseId).query(Integer.class).single();
        if (taken >= capacity) {
            return false;
        }
        betweenCheckAndInsert.run();
        jdbc.sql("INSERT INTO unsafe_lab.enrollments (course_id, student_id) VALUES (?, ?)")
                .params(courseId, studentId).update();
        return true;
    }
}
