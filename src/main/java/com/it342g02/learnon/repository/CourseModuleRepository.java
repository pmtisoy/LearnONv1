package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.CourseModule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface CourseModuleRepository extends JpaRepository<CourseModule, Long> {

    List<CourseModule> findByCourse_IdOrderByCreatedAtAsc(Long courseId);

    List<CourseModule> findByCourse_IdOrderByPositionAscIdAsc(Long courseId);

    @Query("select coalesce(max(m.position), -1) from CourseModule m where m.course.id = :courseId")
    int maxPosition(Long courseId);

    @Query("select m.course.id from CourseModule m where m.id = :moduleId")
    Optional<Long> findCourseIdByModuleId(Long moduleId);

    // Progress dashboards need outlines, never PDF bytes or full lesson bodies.
    @Query("select m.id as id, m.course.id as courseId, m.title as title from CourseModule m "
            + "where m.course.id in :courseIds order by m.position, m.id")
    List<Outline> findOutlines(List<Long> courseIds);

    interface Outline {
        Long getId();
        Long getCourseId();
        String getTitle();
    }

    boolean existsByCourse_Id(Long courseId);
}
