package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.Enrollment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    boolean existsByUser_IdAndCourse_Id(Long userId, Long courseId);

    boolean existsByCourse_Id(Long courseId);

    @Query("select e.course.id from Enrollment e where e.id = :enrollmentId")
    Optional<Long> findCourseIdByEnrollmentId(Long enrollmentId);

    @EntityGraph(attributePaths = {"user", "course"})
    Optional<Enrollment> findByUser_IdAndCourse_Id(Long userId, Long courseId);

    @EntityGraph(attributePaths = {"user", "course"})
    List<Enrollment> findByUser_IdOrderByEnrolledAtDesc(Long userId);

    @EntityGraph(attributePaths = {"user", "course"})
    List<Enrollment> findByCourse_Id(Long courseId);
}
