CREATE TABLE courses (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,
    title       VARCHAR(200) NOT NULL,
    capacity    INTEGER      NOT NULL,
    seats_taken INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_courses_code UNIQUE (code),
    CONSTRAINT ck_courses_capacity CHECK (capacity > 0),
    -- Last line of defence: even a buggy writer cannot commit an oversold counter.
    CONSTRAINT ck_courses_seats_taken CHECK (seats_taken BETWEEN 0 AND capacity)
);

CREATE TABLE students (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_number VARCHAR(32)  NOT NULL,
    full_name      VARCHAR(200) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_students_student_number UNIQUE (student_number)
);

CREATE TABLE enrollments (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    course_id   BIGINT      NOT NULL,
    student_id  BIGINT      NOT NULL,
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_enrollments_course FOREIGN KEY (course_id) REFERENCES courses (id),
    CONSTRAINT fk_enrollments_student FOREIGN KEY (student_id) REFERENCES students (id),
    CONSTRAINT uq_enrollments_course_student UNIQUE (course_id, student_id)
);

CREATE INDEX ix_enrollments_student ON enrollments (student_id);

-- One row per successful enrollment request. It stores the original outcome rather than a
-- foreign key to enrollments, so a retry gets the same answer even after a cancellation.
CREATE TABLE idempotency_records (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    course_id       BIGINT      NOT NULL,
    student_id      BIGINT      NOT NULL,
    enrollment_id   BIGINT,
    enrolled_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
