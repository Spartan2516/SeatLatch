package io.github.spartan2516.seatrush.lab;

import io.github.spartan2516.seatlatch.SeatLatchApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The unmodified SeatLatch application plus the unsafe endpoint, so both run in the same process. */
public final class LabServer {

    @Configuration
    @Import(UnsafeEnrollmentController.class)
    static class UnsafeLabConfiguration {

        @Bean
        UnsafeEnrollmentService unsafeEnrollmentService(JdbcClient jdbc) {
            return new UnsafeEnrollmentService(jdbc);
        }
    }

    private LabServer() {
    }

    public static void main(String[] args) {
        new SpringApplicationBuilder(SeatLatchApplication.class, UnsafeLabConfiguration.class).run(args);
    }
}
