package io.github.spartan2516.seatlatch.service;

import io.github.spartan2516.seatlatch.domain.Course;
import io.github.spartan2516.seatlatch.domain.ErrorCode;
import io.github.spartan2516.seatlatch.domain.SeatLatchException;
import io.github.spartan2516.seatlatch.domain.Student;
import io.github.spartan2516.seatlatch.persistence.CourseRepository;
import io.github.spartan2516.seatlatch.persistence.StudentRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/** Courses and students. Every operation is a single statement, so no explicit transaction is needed. */
@Service
public class CatalogService {

    private final CourseRepository courses;
    private final StudentRepository students;

    public CatalogService(CourseRepository courses, StudentRepository students) {
        this.courses = courses;
        this.students = students;
    }

    public Course createCourse(String code, String title, int capacity) {
        return courses.insert(code, title, capacity);
    }

    public Course getCourse(long id) {
        return courses.findById(id).orElseThrow(() -> new SeatLatchException(ErrorCode.COURSE_NOT_FOUND,
                "Course %d does not exist".formatted(id)));
    }

    public List<Course> listCourses(int limit, long offset) {
        return courses.findPage(limit, offset);
    }

    public Student createStudent(String studentNumber, String fullName) {
        return students.insert(studentNumber, fullName);
    }

    public Student getStudent(long id) {
        return students.findById(id).orElseThrow(() -> new SeatLatchException(ErrorCode.STUDENT_NOT_FOUND,
                "Student %d does not exist".formatted(id)));
    }
}
