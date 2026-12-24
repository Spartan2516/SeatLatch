package io.github.spartan2516.seatlatch.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A minimal HTTP client, so the tests exercise the API exactly as an external caller would. */
public final class ApiClient {

    public record Response(int status, JsonNode body, HttpResponse<String> raw) {

        public String code() {
            return body.path("code").asString();
        }
    }

    private static final JsonMapper JSON = JsonMapper.shared();

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final String baseUrl;

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public long createCourse(int capacity) {
        return post("/api/v1/courses", """
                {"code": "%s", "title": "Databases", "capacity": %d}
                """.formatted(unique(), capacity)).body().path("id").asLong();
    }

    public long createStudent() {
        return post("/api/v1/students", """
                {"studentNumber": "%s", "fullName": "Test Student"}
                """.formatted(unique())).body().path("id").asLong();
    }

    public Response enroll(long courseId, long studentId, String key) {
        return send(request("/api/v1/courses/" + courseId + "/enrollments")
                .header("Idempotency-Key", key)
                .POST(BodyPublishers.ofString("{\"studentId\": " + studentId + "}")));
    }

    public Response post(String path, String json) {
        return send(request(path).POST(BodyPublishers.ofString(json)));
    }

    public Response get(String path) {
        return send(request(path).GET());
    }

    public Response delete(String path) {
        return send(request(path).DELETE());
    }

    public static String unique() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json");
    }

    private Response send(HttpRequest.Builder builder) {
        try {
            HttpResponse<String> response = http.send(builder.build(), BodyHandlers.ofString());
            String body = response.body();
            return new Response(response.statusCode(), JSON.readTree(body.isBlank() ? "{}" : body), response);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
