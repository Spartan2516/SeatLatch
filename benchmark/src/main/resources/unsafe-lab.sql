-- A separate schema for the deliberately broken comparison. The production tables are untouched.
-- It keeps the per-student unique constraint to show that this alone does not protect capacity.
CREATE SCHEMA unsafe_lab;

CREATE TABLE unsafe_lab.courses (
    id       BIGINT PRIMARY KEY,
    capacity INTEGER NOT NULL
);

CREATE TABLE unsafe_lab.enrollments (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    course_id  BIGINT NOT NULL REFERENCES unsafe_lab.courses (id),
    student_id BIGINT NOT NULL,
    UNIQUE (course_id, student_id)
);
