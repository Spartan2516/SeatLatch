package io.github.spartan2516.seatlatch.domain;

import java.time.Instant;

public record Student(long id, String studentNumber, String fullName, Instant createdAt) {
}
