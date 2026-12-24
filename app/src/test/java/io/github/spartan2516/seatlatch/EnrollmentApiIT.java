package io.github.spartan2516.seatlatch;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.spartan2516.seatlatch.support.ApiClient;
import io.github.spartan2516.seatlatch.support.ApiClient.Response;
import io.github.spartan2516.seatlatch.support.ApiIntegrationTest;
import io.github.spartan2516.seatlatch.support.TestDatabase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class EnrollmentApiIT extends ApiIntegrationTest {

    @Test
    void enrollsAndReportsAvailability() {
        long course = api.createCourse(2);
        long student = api.createStudent();

        assertThat(api.enroll(course, student, "enroll-" + course).status()).isEqualTo(201);

        Response availability = api.get("/api/v1/courses/" + course + "/availability");
        assertThat(availability.body().path("seatsTaken").asInt()).isEqualTo(1);
        assertThat(availability.body().path("seatsAvailable").asInt()).isEqualTo(1);
        assertThat(availability.body().path("full").asBoolean()).isFalse();
        assertThat(api.get("/api/v1/courses/" + course + "/enrollments").body()).hasSize(1);
    }

    @Test
    void retryingASuccessfulRequestDoesNotConsumeAnotherSeat() {
        long course = api.createCourse(5);
        long student = api.createStudent();
        String key = "retry-" + course;

        Response first = api.enroll(course, student, key);
        Response retry = api.enroll(course, student, key);

        assertThat(first.status()).isEqualTo(201);
        assertThat(retry.status()).isEqualTo(200);
        assertThat(retry.raw().headers().firstValue("Idempotent-Replayed")).contains("true");
        assertThat(retry.body()).isEqualTo(first.body());
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
        assertThat(TestDatabase.enrollments(course)).isEqualTo(1);
    }

    @Test
    void refusesToReuseAKeyForADifferentStudent() {
        long course = api.createCourse(5);
        String key = "reuse-" + course;
        api.enroll(course, api.createStudent(), key);

        Response reused = api.enroll(course, api.createStudent(), key);

        assertThat(reused.status()).isEqualTo(422);
        assertThat(reused.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(TestDatabase.enrollments(course)).isEqualTo(1);
    }

    @Test
    void refusesASecondEnrollmentOfTheSameStudentUnderANewKey() {
        long course = api.createCourse(5);
        long student = api.createStudent();
        api.enroll(course, student, "first-" + course);

        Response second = api.enroll(course, student, "second-" + course);

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.code()).isEqualTo("ALREADY_ENROLLED");
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
    }

    @Test
    void cancellingReleasesTheSeatAndARefusedKeyCanThenSucceed() {
        long course = api.createCourse(1);
        long waiting = api.createStudent();
        long enrollment = api.enroll(course, api.createStudent(), "holder-" + course).body().path("id").asLong();
        String key = "waiting-" + course;
        assertThat(api.enroll(course, waiting, key).code()).isEqualTo("COURSE_FULL");

        assertThat(api.delete("/api/v1/enrollments/" + enrollment).status()).isEqualTo(204);

        assertThat(api.enroll(course, waiting, key).status()).isEqualTo(201);
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
        assertThat(api.delete("/api/v1/enrollments/" + enrollment).code()).isEqualTo("ENROLLMENT_NOT_FOUND");
    }

    @Test
    void validatesCoursesAndStudents() {
        assertThat(api.post("/api/v1/courses", "{\"code\": \"\", \"title\": \"x\", \"capacity\": 0}").code())
                .isEqualTo("VALIDATION_FAILED");
        String course = "{\"code\": \"%s\", \"title\": \"x\", \"capacity\": 1}".formatted(ApiClient.unique());
        assertThat(api.post("/api/v1/courses", course).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/courses", course).code()).isEqualTo("COURSE_CODE_TAKEN");
        String student = "{\"studentNumber\": \"%s\", \"fullName\": \"x\"}".formatted(ApiClient.unique());
        assertThat(api.post("/api/v1/students", student).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/students", student).code()).isEqualTo("STUDENT_NUMBER_TAKEN");
    }

    @Test
    void returnsProblemDocumentsForMissingResources() {
        Response course = api.get("/api/v1/courses/999999999");
        assertThat(course.status()).isEqualTo(404);
        assertThat(course.code()).isEqualTo("COURSE_NOT_FOUND");
        assertThat(course.raw().headers().firstValue("Content-Type")).contains("application/problem+json");
        assertThat(api.enroll(999999999, api.createStudent(), "missing-course").code()).isEqualTo("COURSE_NOT_FOUND");
        assertThat(api.get("/api/v1/courses?limit=100000").code()).isEqualTo("VALIDATION_FAILED");
        assertThat(api.get("/no-such-path").status()).isEqualTo(404);
    }

    @Test
    void publishesAnOpenApiDocument() throws IOException {
        Response document = api.get("/v3/api-docs");
        // docs/openapi.json is a copy of this file.
        Files.writeString(Path.of("target", "openapi.json"), document.body().toPrettyString() + "\n");

        assertThat(document.body().path("paths").propertyNames())
                .contains("/api/v1/courses/{courseId}/enrollments", "/api/v1/courses/{courseId}/availability");
        assertThat(document.body().at("/paths/~1api~1v1~1courses/post/responses").propertyNames()).containsExactly("201");
        assertThat(document.body().at("/paths/~1api~1v1~1students/post/responses").propertyNames()).containsExactly("201");
    }
}
