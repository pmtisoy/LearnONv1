package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.*;
import com.it342g02.learnon.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Deterministic events catch up when opened, even if the hosted server was asleep.
 * Only read receipts are persisted. A new deadline produces different event keys. */
@Service
@Transactional
public class NotificationService {
    private final UserRepository users;
    private final EnrollmentRepository enrollments;
    private final QuizRepository quizzes;
    private final QuizAttemptRepository attempts;
    private final NotificationReceiptRepository receipts;
    private final QuizService quizService;

    public NotificationService(UserRepository users, EnrollmentRepository enrollments, QuizRepository quizzes,
            QuizAttemptRepository attempts, NotificationReceiptRepository receipts, QuizService quizService) {
        this.users = users; this.enrollments = enrollments; this.quizzes = quizzes;
        this.attempts = attempts; this.receipts = receipts; this.quizService = quizService;
    }
    public List<NotificationView> list(String email) {
        User learner = learner(email, false);
        Set<String> read = receipts.findByUser_Id(learner.getId()).stream()
                .map(NotificationReceipt::getEventKey).collect(Collectors.toSet());
        Instant now = Instant.now();
        List<NotificationView> events = new ArrayList<>();
        var memberships = enrollments.findByUser_IdOrderByEnrolledAtDesc(learner.getId()).stream()
                .sorted(Comparator.comparing(e -> e.getCourse().getId())).toList();
        for (Enrollment enrollment : memberships) {
            Course course = enrollment.getCourse();
            // Current-user summaries grade due attempts under the existing course lock.
            quizService.list(course.getId(), email);
            for (Quiz quiz : quizzes.findByCourse_IdOrderByDueAtAsc(course.getId())) {
                QuizAttempt attempt = attempts.findByQuiz_IdAndLearner_Id(quiz.getId(), learner.getId()).orElse(null);
                Instant joined = enrollment.getEnrolledAt().atZone(ZoneId.systemDefault()).toInstant();
                Instant eligible = joined.isAfter(quiz.getCreatedAt()) ? joined : quiz.getCreatedAt();
                if (!course.isArchived()) for (int hours : List.of(24, 12, 6, 1)) {
                    Instant scheduled = quiz.getDueAt().minus(Duration.ofHours(hours));
                    if (scheduled.isBefore(eligible) || scheduled.isAfter(now)) continue;
                    if (attempt != null && attempt.getSubmittedAt() != null && !scheduled.isBefore(attempt.getSubmittedAt())) continue;
                    String key = "quiz:" + quiz.getId() + ":" + quiz.getDueAt() + ":reminder:" + hours;
                    events.add(new NotificationView(key, "QUIZ_DEADLINE", course.getId(), course.getTitle(), quiz.getId(),
                            quiz.getTitle(), hours, scheduled, quiz.getDueAt(), read.contains(key)));
                }
                if (attempt != null && QuizService.resultsVisible(quiz, attempt)) {
                    String key = "quiz:" + quiz.getId() + ":attempt:" + attempt.getId() + ":graded";
                    events.add(new NotificationView(key, "QUIZ_GRADED", course.getId(), course.getTitle(), quiz.getId(),
                            quiz.getTitle(), null, attempt.getGradedAt(), quiz.getDueAt(), read.contains(key)));
                }
            }
        }
        return events.stream().sorted(Comparator.comparing(NotificationView::scheduledAt).reversed()
                .thenComparing(NotificationView::key)).toList();
    }
    public void markRead(String email, String key) {
        User learner = learner(email, true); // serialize receipts for this account
        if (list(email).stream().noneMatch(event -> event.key().equals(key)))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found.");
        if (!receipts.existsByUser_IdAndEventKey(learner.getId(), key))
            receipts.save(new NotificationReceipt(learner, key));
    }
    public void markAllRead(String email) {
        User learner = learner(email, true);
        for (NotificationView event : list(email)) if (!event.read())
            receipts.save(new NotificationReceipt(learner, event.key()));
    }
    private User learner(String email, boolean lock) {
        User user = (lock ? users.findLockedByEmail(email) : users.findByEmail(email))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to view notifications."));
        if (!"LEARNER".equals(user.getRole()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Learner access is required.");
        return user;
    }
    public record NotificationView(String key, String type, Long courseId, String courseTitle, Long quizId,
            String quizTitle, Integer hoursBefore, Instant scheduledAt, Instant dueAt, boolean read) {}
}
