package io.github.spartan2516.seatlatch.domain;

/** A refused business operation. Unchecked, so throwing it rolls back the current transaction. */
public class SeatLatchException extends RuntimeException {

    private final ErrorCode code;

    public SeatLatchException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public SeatLatchException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
