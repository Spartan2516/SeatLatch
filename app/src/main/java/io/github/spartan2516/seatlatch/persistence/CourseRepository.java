package io.github.spartan2516.seatlatch.persistence;

import io.github.spartan2516.seatlatch.domain.Course;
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
public class CourseRepository {

    private static final String COLUMNS = "id, code, title, capacity, seats_taken, created_at";

    private static final RowMapper<Course> MAPPER = (rs, row) -> new Course(
            rs.getLong("id"),
            rs.getString("code"),
            rs.getString("title"),
            rs.getInt("capacity"),
            rs.getInt("seats_taken"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    public CourseRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Course insert(String code, String title, int capacity) {
        try {
            return jdbc.sql("INSERT INTO courses (code, title, capacity) VALUES (?, ?, ?) RETURNING " + COLUMNS)
                    .params(code, title, capacity)
                    .query(MAPPER)
                    .single();
        } catch (DataIntegrityViolationException e) {
            if (Constraints.COURSE_CODE.equals(Constraints.violated(e))) {
                throw new SeatLatchException(ErrorCode.COURSE_CODE_TAKEN,
                        "A course with code '%s' already exists".formatted(code), e);
            }
            throw e;
        }
    }

    public Optional<Course> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM courses WHERE id = ?").param(id).query(MAPPER).optional();
    }

    public List<Course> findPage(int limit, long offset) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM courses ORDER BY id LIMIT ? OFFSET ?")
                .params(limit, offset)
                .query(MAPPER)
                .list();
    }

    /**
     * Reads the course and holds an exclusive row lock on it until the current transaction ends.
     * Any other transaction, from any application instance, waits here for its turn and then sees
     * the committed seat count.
     */
    public Optional<Course> lockById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM courses WHERE id = ? FOR UPDATE")
                .param(id)
                .query(MAPPER)
                .optional();
    }

    /** Requires the row lock from {@link #lockById(long)}. */
    public void takeSeat(long id) {
        jdbc.sql("UPDATE courses SET seats_taken = seats_taken + 1 WHERE id = ?").param(id).update();
    }

    /** Requires the row lock from {@link #lockById(long)}. */
    public void releaseSeat(long id) {
        jdbc.sql("UPDATE courses SET seats_taken = seats_taken - 1 WHERE id = ?").param(id).update();
    }
}
