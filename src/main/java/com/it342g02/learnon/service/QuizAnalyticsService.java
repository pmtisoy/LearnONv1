package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.*;
import com.it342g02.learnon.repository.QuizRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class QuizAnalyticsService {
    private final QuizRepository quizzes;
    private final CourseService courses;
    private final QuizService quizService;
    public QuizAnalyticsService(QuizRepository quizzes, CourseService courses, QuizService quizService) {
        this.quizzes = quizzes; this.courses = courses; this.quizService = quizService;
    }
    public AnalyticsView get(Long quizId, String email) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Quiz not found."));
        courses.requireTeacherOwnedCourse(quiz.getCourse().getId(), email);
        courses.lockCourse(quiz.getCourse().getId());
        if (Instant.now().isBefore(quiz.getDueAt()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Question analytics are available after the deadline.");
        List<QuizAttempt> graded = quizService.gradeAndGetCourseAttempts(quiz.getCourse().getId()).stream()
                .filter(a -> a.getQuiz().getId().equals(quizId) && a.getGradedAt() != null).toList();
        List<QuestionStats> stats = new ArrayList<>();
        for (QuizQuestion question : quiz.getQuestions()) {
            int[] counts = new int[question.getChoices().size()];
            for (QuizAttempt attempt : graded) for (QuizAnswer answer : attempt.getAnswers())
                if (answer.getQuestion().getId().equals(question.getId())) counts[answer.getSelectedChoice() - 1]++;
            int correct = counts[question.getCorrectChoice() - 1];
            int answered = Arrays.stream(counts).sum();
            List<ChoiceStats> choices = new ArrayList<>();
            for (int i = 0; i < counts.length; i++) choices.add(new ChoiceStats(i + 1, question.getChoices().get(i), counts[i], i + 1 == question.getCorrectChoice()));
            stats.add(new QuestionStats(question.getId(), question.getPrompt(), correct, answered - correct,
                    graded.size() - answered, graded.isEmpty() ? 0 : correct * 100.0 / graded.size(), choices));
        }
        return new AnalyticsView(quizId, quiz.getTitle(), graded.size(),
                graded.stream().filter(a -> a.getSubmittedAt() != null).count(), stats);
    }
    public record AnalyticsView(Long quizId, String title, int gradedAttempts, long submittedAttempts, List<QuestionStats> questions) {}
    public record QuestionStats(Long questionId, String prompt, int correct, int incorrect, int unanswered,
            double correctPercentage, List<ChoiceStats> choices) {}
    public record ChoiceStats(int choice, String text, int count, boolean correct) {}
}
