package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.Course;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

public interface CourseRepository extends JpaRepository<Course, Long> {

    List<Course> findByPublishedTrueAndArchivedFalse();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Course c where c.id = :id")
    Optional<Course> findLockedById(Long id);

    List<Course> findByTeacher_IdOrderByCreatedAtDesc(Long teacherId);
}
