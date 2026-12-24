package io.github.spartan2516.seatlatch.domain;

import java.time.Instant;

public record Enrollment(long id, long courseId, long studentId, Instant enrolledAt) {
}
