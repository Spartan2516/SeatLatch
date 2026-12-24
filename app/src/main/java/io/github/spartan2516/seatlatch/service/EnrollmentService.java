package io.github.spartan2516.seatlatch.service;

import io.github.spartan2516.seatlatch.domain.Course;
import io.github.spartan2516.seatlatch.domain.Enrollment;
import io.github.spartan2516.seatlatch.domain.EnrollmentOutcome;
import io.github.spartan2516.seatlatch.domain.ErrorCode;
import io.github.spartan2516.seatlatch.domain.SeatLatchException;
import io.github.spartan2516.seatlatch.persistence.CourseRepository;
import io.github.spartan2516.seatlatch.persistence.EnrollmentRepository;
import io.github.spartan2516.seatlatch.persistence.IdempotencyRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService {

    private final CourseRepository courses;
    private final EnrollmentRepository enrollments;
    private final IdempotencyRepository idempotency;

    public EnrollmentService(CourseRepository courses, EnrollmentRepository enrollments,
                             IdempotencyRepository idempotency) {
        this.courses = courses;
        this.enrollments = enrollments;
        this.idempotency = idempotency;
    }

    /**
     * Enrolls a student in one transaction. Locks are always taken in the same order (idempotency
     * key, then course), so concurrent requests queue instead of deadlocking.
     *
     * <p>Every refusal is thrown, which rolls back the key claim as well. A refused request can
     * therefore be retried with the same key and may succeed once a seat is free.
     */
    @Transactional
    public EnrollmentOutcome enroll(long courseId, long studentId, String idempotencyKey) {
        if (!idempotency.claim(idempotencyKey, courseId, studentId)) {
            return replay(courseId, studentId, idempotencyKey);
        }

        Course course = courses.lockById(courseId).orElseThrow(() -> courseNotFound(courseId));
        if (enrollments.exists(courseId, studentId)) {
            throw new SeatLatchException(ErrorCode.ALREADY_ENROLLED,
                    "Student %d is already enrolled in course %d".formatted(studentId, courseId));
        }
        if (course.isFull()) {
            throw new SeatLatchException(ErrorCode.COURSE_FULL,
                    "Course %d has no seats available".formatted(courseId));
        }

        courses.takeSeat(courseId);
        Enrollment enrollment = enrollments.insert(courseId, studentId);
        idempotency.complete(idempotencyKey, enrollment);
        return new EnrollmentOutcome(enrollment, false);
    }

    @Transactional
    public void cancel(long enrollmentId) {
        Enrollment enrollment = enrollments.findById(enrollmentId)
                .orElseThrow(() -> enrollmentNotFound(enrollmentId));
        courses.lockById(enrollment.courseId());
        // A concurrent cancellation may have deleted the row while this one waited for the lock.
        if (!enrollments.delete(enrollmentId)) {
            throw enrollmentNotFound(enrollmentId);
        }
        courses.releaseSeat(enrollment.courseId());
    }

    @Transactional(readOnly = true)
    public List<Enrollment> listByCourse(long courseId, int limit, long offset) {
        courses.findById(courseId).orElseThrow(() -> courseNotFound(courseId));
        return enrollments.findPageByCourse(courseId, limit, offset);
    }

    private EnrollmentOutcome replay(long courseId, long studentId, String key) {
        Enrollment original = idempotency.findCompleted(key);
        if (original.courseId() != courseId || original.studentId() != studentId) {
            throw new SeatLatchException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different enrollment request");
        }
        return new EnrollmentOutcome(original, true);
    }

    private static SeatLatchException courseNotFound(long id) {
        return new SeatLatchException(ErrorCode.COURSE_NOT_FOUND, "Course %d does not exist".formatted(id));
    }

    private static SeatLatchException enrollmentNotFound(long id) {
        return new SeatLatchException(ErrorCode.ENROLLMENT_NOT_FOUND, "Enrollment %d does not exist".formatted(id));
    }
}
