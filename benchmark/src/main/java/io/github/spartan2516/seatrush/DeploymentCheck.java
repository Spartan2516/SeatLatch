package io.github.spartan2516.seatrush;

import io.github.spartan2516.seatrush.LoadClient.Burst;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs one last-seat rush against instances that are already running, using only the public API. */
final class DeploymentCheck {

    private static final JsonMapper JSON = JsonMapper.shared();

    private final LoadClient client = new LoadClient();
    private final List<String> targets;

    DeploymentCheck(List<String> targets) {
        this.targets = targets;
    }

    boolean run() throws IOException, InterruptedException, ExecutionException {
        String run = UUID.randomUUID().toString().substring(0, 8);
        long course = create("/api/v1/courses",
                "{\"code\": \"RUSH-" + run + "\", \"title\": \"Database Systems\", \"capacity\": 1}");
        List<HttpRequest> requests = new ArrayList<>();
        for (int i = 0; i < SeatRushBenchmark.STUDENTS; i++) {
            long student = create("/api/v1/students",
                    "{\"studentNumber\": \"" + run + "-" + i + "\", \"fullName\": \"Student " + i + "\"}");
            requests.add(LoadClient.enroll(targets.get(i % targets.size()), course, student, run + "-" + i));
        }

        Burst burst = client.burst(requests);
        Map<String, Long> byInstance = burst.samples().stream()
                .collect(Collectors.groupingBy(LoadClient.Sample::instance, Collectors.counting()));
        int winner = 0;
        while (winner < requests.size() - 1 && burst.samples().get(winner).status() != 201) {
            winner++;
        }
        int retryStatus = client.send(requests.get(winner)).status();
        int stored = getJson("/api/v1/courses/" + course + "/enrollments").size();
        int available = getJson("/api/v1/courses/" + course + "/availability").path("seatsAvailable").asInt();

        System.out.printf("Requests by instance:   %s%n", byInstance);
        System.out.printf("Accepted / rejected:    %d / %d%n", burst.count(201), burst.count(409));
        System.out.printf("Retry of the winner:    HTTP %d%n", retryStatus);
        System.out.printf("Stored enrollments:     %d%n", stored);
        System.out.printf("Seats available:        %d%n", available);
        return burst.count(201) == 1 && burst.count(409) == 99 && retryStatus == 200 && stored == 1
                && available == 0 && byInstance.size() == targets.size();
    }

    private long create(String path, String json) throws IOException, InterruptedException {
        LoadClient.Sample response = client.send(LoadClient.post(targets.getFirst() + path, json));
        if (response.status() != 201) {
            throw new IllegalStateException("POST " + path + " returned HTTP " + response.status());
        }
        return JSON.readTree(response.body()).path("id").asLong();
    }

    private JsonNode getJson(String path) throws IOException, InterruptedException {
        return JSON.readTree(client.send(LoadClient.get(targets.getLast() + path)).body());
    }
}
