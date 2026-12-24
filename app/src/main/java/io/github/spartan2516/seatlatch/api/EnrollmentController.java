package io.github.spartan2516.seatlatch.api;

import io.github.spartan2516.seatlatch.domain.Enrollment;
import io.github.spartan2516.seatlatch.domain.EnrollmentOutcome;
import io.github.spartan2516.seatlatch.service.EnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Enrollments")
public class EnrollmentController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String REPLAYED = "Idempotent-Replayed";

    public record EnrollRequest(@NotNull @Min(1) Long studentId) {
    }

    private final EnrollmentService enrollments;

    public EnrollmentController(EnrollmentService enrollments) {
        this.enrollments = enrollments;
    }

    @PostMapping("/courses/{courseId}/enrollments")
    @Operation(summary = "Enroll a student", responses = {
            @ApiResponse(responseCode = "201", description = "Seat secured"),
            @ApiResponse(responseCode = "200", description = "Retry of a successful request; no seat consumed"),
            @ApiResponse(responseCode = "404", description = "Course or student not found"),
            @ApiResponse(responseCode = "409", description = "Course full or student already enrolled"),
            @ApiResponse(responseCode = "422", description = "Key already used for a different request"),
            @ApiResponse(responseCode = "503", description = "Too much contention; retry with the same key")})
    public ResponseEntity<Enrollment> enroll(
            @PathVariable long courseId,
            @Parameter(description = "Unique per enrollment attempt. Reuse it when retrying.")
            @RequestHeader(IDEMPOTENCY_KEY)
            @Pattern(regexp = "[A-Za-z0-9._:-]{1,128}",
                    message = "must be 1 to 128 letters, digits, dots, underscores, colons or hyphens")
            String idempotencyKey,
            @Valid @RequestBody EnrollRequest request) {
        EnrollmentOutcome outcome = enrollments.enroll(courseId, request.studentId(), idempotencyKey);
        return ResponseEntity.status(outcome.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header(REPLAYED, Boolean.toString(outcome.replayed()))
                .body(outcome.enrollment());
    }

    @GetMapping("/courses/{courseId}/enrollments")
    @Operation(summary = "List enrollments in a course")
    public List<Enrollment> list(
            @PathVariable long courseId,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit,
            @RequestParam(defaultValue = "0") @Min(0) long offset) {
        return enrollments.listByCourse(courseId, limit, offset);
    }

    @DeleteMapping("/enrollments/{enrollmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Cancel an enrollment and release its seat")
    public void cancel(@PathVariable long enrollmentId) {
        enrollments.cancel(enrollmentId);
    }
}
