package io.github.spartan2516.seatlatch.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OpenApiConfiguration {

    @Bean
    OpenAPI seatLatchOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SeatLatch API")
                        .version("v1")
                        .description("Course enrollment without double bookings.")
                        .license(new License().name("MIT").url("https://opensource.org/license/mit")))
                .servers(List.of(new Server().url("/")));
    }
}
