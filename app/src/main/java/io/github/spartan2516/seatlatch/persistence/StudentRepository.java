package io.github.spartan2516.seatlatch.persistence;

import io.github.spartan2516.seatlatch.domain.ErrorCode;
import io.github.spartan2516.seatlatch.domain.SeatLatchException;
import io.github.spartan2516.seatlatch.domain.Student;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StudentRepository {

    private static final String COLUMNS = "id, student_number, full_name, created_at";

    private static final RowMapper<Student> MAPPER = (rs, row) -> new Student(
            rs.getLong("id"),
            rs.getString("student_number"),
            rs.getString("full_name"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    public StudentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Student insert(String studentNumber, String fullName) {
        try {
            return jdbc.sql("INSERT INTO students (student_number, full_name) VALUES (?, ?) RETURNING " + COLUMNS)
                    .params(studentNumber, fullName)
                    .query(MAPPER)
                    .single();
        } catch (DataIntegrityViolationException e) {
            if (Constraints.STUDENT_NUMBER.equals(Constraints.violated(e))) {
                throw new SeatLatchException(ErrorCode.STUDENT_NUMBER_TAKEN,
                        "A student with number '%s' already exists".formatted(studentNumber), e);
            }
            throw e;
        }
    }

    public Optional<Student> findById(long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM students WHERE id = ?").param(id).query(MAPPER).optional();
    }
}
