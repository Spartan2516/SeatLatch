package io.github.spartan2516.seatrush;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Sends requests and times them from just before sending until the whole response has arrived. */
final class LoadClient {

    record Sample(int status, String instance, String body, long sentAtNanos, double latencyMs) {
    }

    record Burst(List<Sample> samples, long releasedAtNanos, double wallMs) {

        double throughput() {
            return samples.size() / (wallMs / 1000);
        }

        long count(int status) {
            return samples.stream().filter(sample -> sample.status() == status).count();
        }
    }

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /** Holds every request at a gate and then releases them all at once. */
    Burst burst(List<HttpRequest> requests) throws InterruptedException, ExecutionException {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch gate = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Sample>> futures = new ArrayList<>();
            for (HttpRequest request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    gate.await();
                    return send(request);
                }));
            }
            ready.await();
            long start = System.nanoTime();
            gate.countDown();
            List<Sample> samples = new ArrayList<>();
            for (Future<Sample> future : futures) {
                samples.add(future.get());
            }
            return new Burst(samples, start, (System.nanoTime() - start) / 1e6);
        }
    }

    Sample send(HttpRequest request) throws IOException, InterruptedException {
        long start = System.nanoTime();
        HttpResponse<String> response = http.send(request, BodyHandlers.ofString());
        double latencyMs = (System.nanoTime() - start) / 1e6;
        String instance = response.headers().firstValue("X-SeatLatch-Instance").orElse("unknown");
        return new Sample(response.statusCode(), instance, response.body(), start, latencyMs);
    }

    boolean isHealthy(String baseUrl) throws InterruptedException {
        try {
            return send(get(baseUrl + "/actuator/health/readiness")).status() == 200;
        } catch (IOException e) {
            return false;
        }
    }

    static HttpRequest get(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build();
    }

    static HttpRequest post(String url, String json) {
        return postBuilder(url, json).build();
    }

    static HttpRequest enroll(String baseUrl, long courseId, long studentId, String key) {
        return postBuilder(baseUrl + "/api/v1/courses/" + courseId + "/enrollments", student(studentId))
                .header("Idempotency-Key", key)
                .build();
    }

    static HttpRequest enrollUnsafely(String baseUrl, long courseId, long studentId) {
        return post(baseUrl + "/unsafe-lab/courses/" + courseId + "/enrollments", student(studentId));
    }

    private static String student(long studentId) {
        return "{\"studentId\": " + studentId + "}";
    }

    private static HttpRequest.Builder postBuilder(String url, String json) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(json));
    }
}
