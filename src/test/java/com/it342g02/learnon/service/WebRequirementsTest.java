package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:web-requirements;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.properties.hibernate.default_schema=PUBLIC", "spring.jpa.hibernate.ddl-auto=create-drop",
    "learnon.quiz.grading-interval-ms=3600000"
})
class WebRequirementsTest {
    @Autowired UserService users;
    @Autowired CourseService courses;
    @Autowired EnrollmentService enrollments;
    @Autowired QuizService quizzes;
    @Autowired NotificationService notifications;
    @Autowired QuizAnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Value("${spring.jpa.properties.hibernate.default_schema}") String schema;

    @Test void sparseChoicesAreCompactedAndCorrectAnswerIsRemapped() {
        var f = fixture();
        var quiz = create(f, List.of("", "True", "", "False"), 4);
        assertEquals(List.of("True", "False"), quiz.questions().get(0).choices());
        assertEquals(2, quiz.questions().get(0).correctChoice());
        var attempt = quizzes.startAttempt(quiz.id(), f.learner().getEmail());
        assertNull(attempt.questions().get(0).correctChoice());
        assertStatus(HttpStatus.BAD_REQUEST, () -> quizzes.saveAnswers(quiz.id(), f.learner().getEmail(),
                List.of(new QuizService.AnswerInput(attempt.questions().get(0).id(), 3))));
        assertStatus(HttpStatus.BAD_REQUEST, () -> create(f, List.of("Only one", "", "", ""), 1));
        assertStatus(HttpStatus.BAD_REQUEST, () -> create(f, List.of("A", "B", "", ""), 3));
        assertStatus(HttpStatus.BAD_REQUEST, () -> create(f, List.of("A", "B", "C", "D", "E", "F", "G"), 1));
    }

    @Test void sixChoiceGradingAndTeacherAnalyticsRespectDeadlineAndOwnership() {
        var f = fixture();
        var quiz = create(f, List.of("A", "B", "C", "D", "E", "F"), 6);
        assertStatus(HttpStatus.CONFLICT, () -> analytics.get(quiz.id(), f.teacher().getEmail()));
        assertStatus(HttpStatus.FORBIDDEN, () -> analytics.get(quiz.id(), f.learner().getEmail()));
        var otherTeacher = user(true);
        assertStatus(HttpStatus.FORBIDDEN, () -> analytics.get(quiz.id(), otherTeacher.getEmail()));
        var attempt = quizzes.startAttempt(quiz.id(), f.learner().getEmail());
        quizzes.submitAttempt(quiz.id(), f.learner().getEmail(), List.of(new QuizService.AnswerInput(attempt.questions().get(0).id(), 6)));
        jdbc.update("update " + schema + ".quizzes set due_at=? where id=?", Instant.now().minusSeconds(10), quiz.id());
        var stats = analytics.get(quiz.id(), f.teacher().getEmail());
        assertEquals(1, stats.gradedAttempts());
        assertEquals(1, stats.questions().get(0).correct());
        assertEquals(100.0, stats.questions().get(0).correctPercentage());
        assertEquals(1, stats.questions().get(0).choices().get(5).count());
        assertEquals(1, quizzes.getAttempt(quiz.id(), f.learner().getEmail()).score());
    }

    @Test void allElapsedRemindersPersistReadStatePrivatelyAndDoNotRepeat() {
        var f = fixture();
        var quiz = create(f, List.of("True", "False"), 1);
        jdbc.update("update " + schema + ".quizzes set due_at=?, created_at=? where id=?", Instant.now().plusSeconds(1800), Instant.now().minusSeconds(172800), quiz.id());
        jdbc.update("update " + schema + ".enrollments set enrolled_at=? where course_id=?", java.time.LocalDateTime.now().minusDays(2), f.course().getId());
        var events = notifications.list(f.learner().getEmail());
        assertEquals(List.of(1, 6, 12, 24), events.stream().map(NotificationService.NotificationView::hoursBefore).toList());
        notifications.markRead(f.learner().getEmail(), events.get(0).key());
        notifications.markRead(f.learner().getEmail(), events.get(0).key());
        assertEquals(1, notifications.list(f.learner().getEmail()).stream().filter(NotificationService.NotificationView::read).count());
        var stranger = user(false);
        assertStatus(HttpStatus.NOT_FOUND, () -> notifications.markRead(stranger.getEmail(), events.get(0).key()));
        notifications.markAllRead(f.learner().getEmail());
        assertTrue(notifications.list(f.learner().getEmail()).stream().allMatch(NotificationService.NotificationView::read));
        assertStatus(HttpStatus.FORBIDDEN, () -> notifications.list(f.teacher().getEmail()));
    }

    @Test void newlyCreatedQuizDoesNotInventEarlierRemindersAndCategoryIsSaved() {
        var f = fixture();
        var quiz = create(f, List.of("True", "False"), 1);
        jdbc.update("update " + schema + ".quizzes set due_at=? where id=?", Instant.now().plusSeconds(1800), quiz.id());
        assertTrue(notifications.list(f.learner().getEmail()).isEmpty());
        assertEquals("Science", courses.getById(f.course().getId(), f.teacher().getEmail()).getCategory());
    }

    private QuizService.QuizView create(Fixture f, List<String> choices, int correct) {
        return quizzes.create(f.course().getId(), f.teacher().getEmail(), new QuizService.QuizInput("Question check", Instant.now().plusSeconds(172800),
                List.of(new QuizService.QuestionInput("Choose", choices, correct))));
    }
    private Fixture fixture() {
        var teacher = user(true); var learner = user(false);
        var course = new Course(); course.setTitle("Web requirements"); course.setCategory(" Science "); course.setPublished(true);
        course = courses.create(course, teacher.getEmail());
        enrollments.enroll(learner.getId(), course.getId(), learner.getEmail());
        return new Fixture(teacher, learner, course);
    }
    private User user(boolean teacher) {
        var user = new User(); user.setFirstName("Web"); user.setLastName("Tester");
        user.setEmail(UUID.randomUUID() + "@web.example.com"); user.setPassword("test-password");
        user = users.create(user); if (teacher) users.changeRole(user.getEmail(), "TEACHER"); return user;
    }
    private void assertStatus(HttpStatus status, Runnable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
    private record Fixture(User teacher, User learner, Course course) {}
}
