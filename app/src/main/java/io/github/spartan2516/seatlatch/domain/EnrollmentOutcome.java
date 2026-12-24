package io.github.spartan2516.seatlatch.domain;

/**
 * @param replayed true when this is the stored answer to an earlier request with the same key
 */
public record EnrollmentOutcome(Enrollment enrollment, boolean replayed) {
}
