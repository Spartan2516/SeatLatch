package io.github.spartan2516.seatrush.lab;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UnsafeEnrollmentController {

    public record EnrollRequest(long studentId) {
    }

    private final UnsafeEnrollmentService service;

    public UnsafeEnrollmentController(UnsafeEnrollmentService service) {
        this.service = service;
    }

    @PostMapping("/unsafe-lab/courses/{courseId}/enrollments")
    public ResponseEntity<Void> enroll(@PathVariable long courseId, @RequestBody EnrollRequest request) {
        boolean enrolled = service.enroll(courseId, request.studentId());
        return ResponseEntity.status(enrolled ? HttpStatus.CREATED : HttpStatus.CONFLICT).build();
    }
}
