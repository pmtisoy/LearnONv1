package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.Quiz;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface QuizRepository extends JpaRepository<Quiz, Long> {

    List<Quiz> findByCourse_IdOrderByDueAtAsc(Long courseId);

    boolean existsByCourse_Id(Long courseId);

    @Query("""
            select q.course.id as courseId, count(q) as total
            from Quiz q where q.course.id in :courseIds
            group by q.course.id
            """)
    List<CourseQuizCount> countByCourses(Collection<Long> courseIds);

    interface CourseQuizCount {
        Long getCourseId();
        long getTotal();
    }
}
