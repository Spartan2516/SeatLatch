package io.github.spartan2516.seatlatch.domain;

/** Stable, machine-readable reasons a request can be refused. */
public enum ErrorCode {
    COURSE_NOT_FOUND,
    STUDENT_NOT_FOUND,
    ENROLLMENT_NOT_FOUND,
    COURSE_FULL,
    ALREADY_ENROLLED,
    COURSE_CODE_TAKEN,
    STUDENT_NUMBER_TAKEN,
    IDEMPOTENCY_KEY_REUSED
}
