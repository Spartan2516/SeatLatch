package io.github.spartan2516.seatlatch.api;

import io.github.spartan2516.seatlatch.domain.Student;
import io.github.spartan2516.seatlatch.service.CatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/students")
@Tag(name = "Students")
public class StudentController {

    public record CreateStudentRequest(
            @NotBlank @Size(max = 32) String studentNumber,
            @NotBlank @Size(max = 200) String fullName) {
    }

    private final CatalogService catalog;

    public StudentController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @PostMapping
    @Operation(summary = "Register a student")
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<Student> create(@Valid @RequestBody CreateStudentRequest request) {
        Student student = catalog.createStudent(request.studentNumber().strip(), request.fullName().strip());
        return ResponseEntity.created(URI.create("/api/v1/students/" + student.id())).body(student);
    }

    @GetMapping("/{studentId}")
    @Operation(summary = "Get a student")
    public Student get(@PathVariable long studentId) {
        return catalog.getStudent(studentId);
    }
}
