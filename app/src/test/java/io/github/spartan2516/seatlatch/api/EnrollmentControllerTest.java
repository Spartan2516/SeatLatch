package io.github.spartan2516.seatlatch.api;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.spartan2516.seatlatch.domain.Enrollment;
import io.github.spartan2516.seatlatch.domain.EnrollmentOutcome;
import io.github.spartan2516.seatlatch.service.EnrollmentService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

@WebMvcTest(EnrollmentController.class)
class EnrollmentControllerTest {

    private static final String PATH = "/api/v1/courses/7/enrollments";
    private static final Enrollment ENROLLMENT = new Enrollment(99, 7, 42, Instant.EPOCH);

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private EnrollmentService service;

    @Test
    void distinguishesANewEnrollmentFromAReplay() throws Exception {
        when(service.enroll(7, 42, "k"))
                .thenReturn(new EnrollmentOutcome(ENROLLMENT, false), new EnrollmentOutcome(ENROLLMENT, true));

        mvc.perform(post(PATH).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\": 42}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(header().exists("X-SeatLatch-Instance"))
                .andExpect(jsonPath("$.id").value(99));
        mvc.perform(post(PATH).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\": 42}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"));
    }

    @Test
    void requiresAnIdempotencyKey() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{\"studentId\": 42}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsAMalformedIdempotencyKey() throws Exception {
        mvc.perform(post(PATH).header("Idempotency-Key", "not a key!").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\": 42}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0]").isNotEmpty());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"studentId\": 0}", "{\"studentId\": null}", "{\"studentId\": \"abc\"}", "not json",
            "{\"studentId\": 1, \"extra\": true}"})
    void rejectsAnInvalidBody(String body) throws Exception {
        mvc.perform(post(PATH).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").exists());
        verifyNoInteractions(service);
    }

    @Test
    void tellsTheClientToRetryWhenTheConnectionPoolIsExhausted() throws Exception {
        when(service.enroll(anyLong(), anyLong(), anyString()))
                .thenThrow(new CannotCreateTransactionException("pool exhausted"));

        mvc.perform(post(PATH).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\": 42}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("TEMPORARILY_UNAVAILABLE"));
    }

    @Test
    void hidesInternalDetailsOfUnexpectedFailures() throws Exception {
        when(service.enroll(anyLong(), anyLong(), anyString())).thenThrow(new IllegalStateException("secret detail"));

        mvc.perform(post(PATH).header("Idempotency-Key", "k").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\": 42}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("The request could not be completed."));
    }
}
