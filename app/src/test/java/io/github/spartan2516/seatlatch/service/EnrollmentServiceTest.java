package io.github.spartan2516.seatlatch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.spartan2516.seatlatch.domain.Course;
import io.github.spartan2516.seatlatch.domain.Enrollment;
import io.github.spartan2516.seatlatch.domain.EnrollmentOutcome;
import io.github.spartan2516.seatlatch.domain.ErrorCode;
import io.github.spartan2516.seatlatch.domain.SeatLatchException;
import io.github.spartan2516.seatlatch.persistence.CourseRepository;
import io.github.spartan2516.seatlatch.persistence.EnrollmentRepository;
import io.github.spartan2516.seatlatch.persistence.IdempotencyRepository;
import java.time.Instant;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTest {

    private static final long COURSE = 7;
    private static final long STUDENT = 42;
    private static final String KEY = "key-1";
    private static final Enrollment ENROLLMENT = new Enrollment(99, COURSE, STUDENT, Instant.EPOCH);

    @Mock
    private CourseRepository courses;
    @Mock
    private EnrollmentRepository enrollments;
    @Mock
    private IdempotencyRepository idempotency;
    @InjectMocks
    private EnrollmentService service;

    @Test
    void locksTheCourseBeforeCheckingAndTakingTheSeat() {
        when(idempotency.claim(KEY, COURSE, STUDENT)).thenReturn(true);
        when(courses.lockById(COURSE)).thenReturn(Optional.of(course(1, 0)));
        when(enrollments.insert(COURSE, STUDENT)).thenReturn(ENROLLMENT);

        EnrollmentOutcome outcome = service.enroll(COURSE, STUDENT, KEY);

        assertThat(outcome).isEqualTo(new EnrollmentOutcome(ENROLLMENT, false));
        InOrder order = inOrder(idempotency, courses, enrollments);
        order.verify(idempotency).claim(KEY, COURSE, STUDENT);
        order.verify(courses).lockById(COURSE);
        order.verify(enrollments).exists(COURSE, STUDENT);
        order.verify(courses).takeSeat(COURSE);
        order.verify(enrollments).insert(COURSE, STUDENT);
        order.verify(idempotency).complete(KEY, ENROLLMENT);
    }

    @Test
    void refusesAFullCourseWithoutWriting() {
        when(idempotency.claim(KEY, COURSE, STUDENT)).thenReturn(true);
        when(courses.lockById(COURSE)).thenReturn(Optional.of(course(1, 1)));

        assertRefused(ErrorCode.COURSE_FULL, () -> service.enroll(COURSE, STUDENT, KEY));

        verify(courses, never()).takeSeat(anyLong());
        verify(enrollments, never()).insert(anyLong(), anyLong());
    }

    @Test
    void reportsAnExistingEnrollmentEvenWhenTheCourseIsFull() {
        when(idempotency.claim(KEY, COURSE, STUDENT)).thenReturn(true);
        when(courses.lockById(COURSE)).thenReturn(Optional.of(course(1, 1)));
        when(enrollments.exists(COURSE, STUDENT)).thenReturn(true);

        assertRefused(ErrorCode.ALREADY_ENROLLED, () -> service.enroll(COURSE, STUDENT, KEY));
    }

    @Test
    void refusesAnUnknownCourse() {
        when(idempotency.claim(KEY, COURSE, STUDENT)).thenReturn(true);
        when(courses.lockById(COURSE)).thenReturn(Optional.empty());

        assertRefused(ErrorCode.COURSE_NOT_FOUND, () -> service.enroll(COURSE, STUDENT, KEY));
    }

    @Test
    void replaysTheStoredOutcomeWithoutTouchingTheCourse() {
        when(idempotency.claim(KEY, COURSE, STUDENT)).thenReturn(false);
        when(idempotency.findCompleted(KEY)).thenReturn(ENROLLMENT);

        assertThat(service.enroll(COURSE, STUDENT, KEY)).isEqualTo(new EnrollmentOutcome(ENROLLMENT, true));

        verifyNoInteractions(courses, enrollments);
        verify(idempotency, never()).complete(anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void refusesAKeyThatBelongsToADifferentRequest() {
        when(idempotency.claim(KEY, COURSE, STUDENT + 1)).thenReturn(false);
        when(idempotency.findCompleted(KEY)).thenReturn(ENROLLMENT);

        assertRefused(ErrorCode.IDEMPOTENCY_KEY_REUSED, () -> service.enroll(COURSE, STUDENT + 1, KEY));
    }

    @Test
    void doesNotReleaseASeatWhenAnotherCancellationWonTheRace() {
        when(enrollments.findById(99)).thenReturn(Optional.of(ENROLLMENT));
        when(enrollments.delete(99)).thenReturn(false);

        assertRefused(ErrorCode.ENROLLMENT_NOT_FOUND, () -> service.cancel(99));

        verify(courses, never()).releaseSeat(anyLong());
    }

    private static Course course(int capacity, int taken) {
        return new Course(COURSE, "CS101", "Databases", capacity, taken, Instant.EPOCH);
    }

    private static void assertRefused(ErrorCode code, ThrowingCallable call) {
        assertThatExceptionOfType(SeatLatchException.class)
                .isThrownBy(call)
                .satisfies(e -> assertThat(e.code()).isEqualTo(code));
    }
}
