package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.Quiz;
import com.it342g02.learnon.entity.QuizAttempt;
import com.it342g02.learnon.repository.QuizRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class CourseResultsService {
    private final CourseService courseService;
    private final ProgressService progressService;
    private final QuizService quizService;
    private final QuizRepository quizRepository;

    public CourseResultsService(CourseService courseService, ProgressService progressService,
                                QuizService quizService, QuizRepository quizRepository) {
        this.courseService = courseService;
        this.progressService = progressService;
        this.quizService = quizService;
        this.quizRepository = quizRepository;
    }

    public CourseResultsView getByCourse(Long courseId, String email) {
        courseService.lockCourse(courseId);
        courseService.requireTeacherOwnedCourse(courseId, email);
        List<Quiz> quizzes = quizRepository.findByCourse_IdOrderByDueAtAsc(courseId);
        Map<LearnerQuiz, QuizAttempt> attempts = new HashMap<>();
        quizService.gradeAndGetCourseAttempts(courseId).forEach(attempt -> attempts.put(
                new LearnerQuiz(attempt.getLearner().getId(), attempt.getQuiz().getId()), attempt));
        List<LearnerResult> learners = progressService.getByCourse(courseId, email).stream().map(progress -> {
            var user = progress.user();
            List<QuizResult> quizResults = quizzes.stream().map(quiz -> {
                QuizAttempt attempt = attempts.get(new LearnerQuiz(user.getId(), quiz.getId()));
                return new QuizResult(quiz.getId(), QuizService.status(quiz, attempt),
                        QuizService.resultsVisible(quiz, attempt) ? attempt.getScore() : null,
                        quiz.getQuestions().size(), attempt == null ? null : attempt.getSubmittedAt());
            }).toList();
            return new LearnerResult(user.getId(), user.getFirstName(), user.getLastName(), user.getEmail(),
                    progress.completedLessons(), progress.totalLessons(), progress.completionPercentage(), quizResults);
        }).toList();
        return new CourseResultsView(courseId, quizzes.stream().map(quiz -> new QuizColumn(
                quiz.getId(), quiz.getTitle(), quiz.getDueAt(), quiz.getQuestions().size())).toList(), learners);
    }

    private record LearnerQuiz(Long userId, Long quizId) {}

    public record CourseResultsView(Long courseId, List<QuizColumn> quizzes, List<LearnerResult> learners) {}

    public record QuizColumn(Long id, String title, Instant dueAt, int questionCount) {}

    public record LearnerResult(Long userId, String firstName, String lastName, String email,
                                int completedLessons, int totalLessons, double completionPercentage,
                                List<QuizResult> quizResults) {}

    public record QuizResult(Long quizId, String status, Integer score, int totalQuestions, Instant submittedAt) {}
}
