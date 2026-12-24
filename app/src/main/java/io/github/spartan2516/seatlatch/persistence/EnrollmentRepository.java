package io.github.spartan2516.seatlatch.persistence;

import io.github.spartan2516.seatlatch.domain.Enrollment;
import io.github.spartan2516.seatlatch.domain.ErrorCode;
import io.github.spartan2516.seatlatch.domain.SeatLatchException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EnrollmentRepository {

    private static final String COLUMNS = "id, course_id, student_id, enrolled_at";

    private static final RowMapper<Enrollment> MAPPER = (rs, row) -> new Enrollment(
            rs.getLong("id"),
            rs.getLong("course_id"),
            rs.getLong("student_id"),
            rs.getObject("enrolled_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    public EnrollmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Relies on the database constraints, so an unknown student fails here and rolls back the transaction. */
    public Enrollment insert(long courseId, long studentId) {
        try {
            return jdbc.sql("INSERT INTO enrollments (course_id, student_id) VALUES (?, ?) RETURNING " + COLUMNS)
                    .params(courseId, studentId)
                    .query(MAPPER)
                    .single();
        } catch (DataIntegrityViolationException e) {
            throw switch (Constraints.violated(e)) {
                case Constraints.ENROLLMENT_STUDENT_FK -> new SeatLatchException(ErrorCode.STUDENT_NOT_FOUND,
                        "Student %d does not exist".formatted(studentId), e);
                case Constraints.ENROLLMENT_COURSE_STUDENT -> new SeatLatchException(ErrorCode.ALREADY_ENROLLED,
                        "Student %d is already enrolled in course %d".formatted(studentId, courseId), e);
                default -> e;
            };
        }
    }

    public boolean exists(long courseId, long studentId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM enrollments WHERE course_id = ? AND student_id = ?)")
                .params(courseId, studentId)
                .query(Boolean.class)
                .single();
    }

    public Optional<Enrollment> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM enrollments WHERE id = ?").param(id).query(MAPPER).optional();
    }

    public List<Enrollment> findPageByCourse(long courseId, int limit, long offset) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM enrollments WHERE course_id = ? ORDER BY id LIMIT ? OFFSET ?")
                .params(courseId, limit, offset)
                .query(MAPPER)
                .list();
    }

    public boolean delete(long id) {
        return jdbc.sql("DELETE FROM enrollments WHERE id = ?").param(id).update() == 1;
    }
}
