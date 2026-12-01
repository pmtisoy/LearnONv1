package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.QuizAttempt;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {

    boolean existsByQuiz_Id(Long quizId);

    boolean existsByQuiz_IdAndLearner_Id(Long quizId, Long learnerId);

    @EntityGraph(attributePaths = {"quiz", "quiz.questions"})
    Optional<QuizAttempt> findByQuiz_IdAndLearner_Id(Long quizId, Long learnerId);

    @EntityGraph(attributePaths = {"quiz", "quiz.questions"})
    List<QuizAttempt> findByGradedAtIsNullAndQuiz_DueAtLessThanEqual(Instant dueAt);

    @Query("""
            select distinct a.quiz.course.id from QuizAttempt a
            where a.gradedAt is null and a.quiz.dueAt <= :now
            order by a.quiz.course.id
            """)
    List<Long> findCourseIdsWithDueAttempts(Instant now);

    @EntityGraph(attributePaths = {"quiz", "quiz.questions", "learner"})
    List<QuizAttempt> findByQuiz_Course_Id(Long courseId);

    @Query("select q.course.id from Quiz q where q.id = :quizId")
    Optional<Long> findCourseIdByQuizId(Long quizId);

    @Query("""
            select a.quiz.course.id as courseId, a.learner.id as learnerId, count(a) as total
            from QuizAttempt a
            where a.quiz.course.id in :courseIds and a.learner.id in :learnerIds
                and (a.submittedAt is not null or a.quiz.dueAt <= :now)
            group by a.quiz.course.id, a.learner.id
            """)
    List<CompletedQuizCount> countCompletedQuizzes(
            Collection<Long> courseIds, Collection<Long> learnerIds, Instant now);

    interface CompletedQuizCount {
        Long getCourseId();
        Long getLearnerId();
        long getTotal();
    }
}
