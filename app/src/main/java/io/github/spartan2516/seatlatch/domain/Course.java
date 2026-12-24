package io.github.spartan2516.seatlatch.domain;

import java.time.Instant;

public record Course(long id, String code, String title, int capacity, int seatsTaken, Instant createdAt) {

    public int seatsAvailable() {
        return capacity - seatsTaken;
    }

    public boolean isFull() {
        return seatsTaken >= capacity;
    }
}
