package io.github.spartan2516.seatlatch.persistence;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

/** Identifies which named database constraint rejected a statement. */
final class Constraints {

    static final String COURSE_CODE = "uq_courses_code";
    static final String STUDENT_NUMBER = "uq_students_student_number";
    static final String ENROLLMENT_STUDENT_FK = "fk_enrollments_student";
    static final String ENROLLMENT_COURSE_STUDENT = "uq_enrollments_course_student";

    private Constraints() {
    }

    static String violated(DataIntegrityViolationException exception) {
        if (exception.getMostSpecificCause() instanceof PSQLException postgres) {
            ServerErrorMessage detail = postgres.getServerErrorMessage();
            if (detail != null && detail.getConstraint() != null) {
                return detail.getConstraint();
            }
        }
        return "";
    }
}
