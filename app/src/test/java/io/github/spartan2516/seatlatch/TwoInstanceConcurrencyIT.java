package io.github.spartan2516.seatlatch;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.spartan2516.seatlatch.support.ApiClient;
import io.github.spartan2516.seatlatch.support.ApiClient.Response;
import io.github.spartan2516.seatlatch.support.TestDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/** Two application contexts, each with its own web server and connection pool, share one database. */
class TwoInstanceConcurrencyIT {

    private static final int STUDENTS = 100;

    private static ConfigurableApplicationContext first;
    private static ConfigurableApplicationContext second;
    private static List<ApiClient> instances;
    private static List<Long> students;

    @BeforeAll
    static void startInstances() {
        first = startInstance("one");
        second = startInstance("two");
        instances = List.of(clientFor(first), clientFor(second));
        students = new ArrayList<>();
        for (int i = 0; i < STUDENTS; i++) {
            students.add(instances.getFirst().createStudent());
        }
    }

    @AfterAll
    static void stopInstances() {
        if (first != null) {
            first.close();
        }
        if (second != null) {
            second.close();
        }
    }

    @RepeatedTest(5)
    void exactlyOneOfOneHundredStudentsGetsTheLastSeat() throws Exception {
        long course = instances.getFirst().createCourse(1);

        List<Response> responses = simultaneously(STUDENTS,
                i -> instances.get(i % 2).enroll(course, students.get(i), "rush-" + course + "-" + i));

        assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.status() == 409 && r.code().equals("COURSE_FULL")).hasSize(99);
        for (String instance : List.of("one", "two")) {
            assertThat(responses)
                    .filteredOn(r -> r.raw().headers().firstValue("X-SeatLatch-Instance").orElse("").equals(instance))
                    .hasSize(50);
        }
        assertThat(TestDatabase.enrollments(course)).isEqualTo(1);
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
    }

    @Test
    void aLargerCourseFillsExactlyToCapacity() throws Exception {
        long course = instances.getFirst().createCourse(30);

        List<Response> responses = simultaneously(STUDENTS,
                i -> instances.get(i % 2).enroll(course, students.get(i), "fill-" + course + "-" + i));

        assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(30);
        assertThat(responses).filteredOn(r -> r.status() == 409).hasSize(70);
        assertThat(TestDatabase.enrollments(course)).isEqualTo(30);
    }

    @Test
    void simultaneousRetriesOfOneRequestTakeOneSeat() throws Exception {
        long course = instances.getFirst().createCourse(50);
        long student = students.getFirst();

        List<Response> responses = simultaneously(40,
                i -> instances.get(i % 2).enroll(course, student, "same-key-" + course));

        assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.status() == 200).hasSize(39);
        assertThat(responses).extracting(r -> r.body().path("id").asLong()).containsOnly(
                responses.getFirst().body().path("id").asLong());
        assertThat(TestDatabase.enrollments(course)).isEqualTo(1);
        assertThat(TestDatabase.seatsTaken(course)).isEqualTo(1);
    }

    private static List<Response> simultaneously(int count, IntFunction<Response> request) throws Exception {
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Response>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return request.apply(index);
                }));
            }
            ready.await();
            start.countDown();
            List<Response> responses = new ArrayList<>();
            for (Future<Response> future : futures) {
                responses.add(future.get());
            }
            return responses;
        }
    }

    private static ConfigurableApplicationContext startInstance(String id) {
        return new SpringApplicationBuilder(SeatLatchApplication.class).run(
                "--server.port=0",
                "--seatlatch.instance-id=" + id,
                "--spring.datasource.url=" + TestDatabase.url(),
                "--spring.datasource.username=postgres");
    }

    private static ApiClient clientFor(ConfigurableApplicationContext context) {
        return new ApiClient(context.getEnvironment().getRequiredProperty("local.server.port", Integer.class));
    }
}
