package io.github.spartan2516.seatlatch.api;

import io.github.spartan2516.seatlatch.domain.Course;
import io.github.spartan2516.seatlatch.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses")
@Tag(name = "Courses")
public class CourseController {

    public record CreateCourseRequest(
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 200) String title,
            @NotNull @Min(1) @Max(10_000) Integer capacity) {
    }

    public record CourseResponse(long id, String code, String title, int capacity, int seatsTaken,
                                 int seatsAvailable, Instant createdAt) {

        static CourseResponse from(Course course) {
            return new CourseResponse(course.id(), course.code(), course.title(), course.capacity(),
                    course.seatsTaken(), course.seatsAvailable(), course.createdAt());
        }
    }

    public record AvailabilityResponse(long courseId, int capacity, int seatsTaken, int seatsAvailable,
                                       boolean full) {
    }

    private final CatalogService catalog;

    public CourseController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @PostMapping
    @Operation(summary = "Create a course")
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<CourseResponse> create(@Valid @RequestBody CreateCourseRequest request) {
        Course course = catalog.createCourse(request.code().strip(), request.title().strip(), request.capacity());
        return ResponseEntity.created(URI.create("/api/v1/courses/" + course.id())).body(CourseResponse.from(course));
    }

    @GetMapping
    @Operation(summary = "List courses")
    public List<CourseResponse> list(
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit,
            @RequestParam(defaultValue = "0") @Min(0) long offset) {
        return catalog.listCourses(limit, offset).stream().map(CourseResponse::from).toList();
    }

    @GetMapping("/{courseId}")
    @Operation(summary = "Get a course")
    public CourseResponse get(@PathVariable long courseId) {
        return CourseResponse.from(catalog.getCourse(courseId));
    }

    @GetMapping("/{courseId}/availability")
    @Operation(summary = "Get seat availability",
            description = "A snapshot for display. Only an enrollment request can secure a seat.")
    public AvailabilityResponse availability(@PathVariable long courseId) {
        Course course = catalog.getCourse(courseId);
        return new AvailabilityResponse(course.id(), course.capacity(), course.seatsTaken(),
                course.seatsAvailable(), course.isFull());
    }
}
