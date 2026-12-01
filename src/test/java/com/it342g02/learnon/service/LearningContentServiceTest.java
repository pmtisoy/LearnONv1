package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.Course;
import com.it342g02.learnon.entity.Quiz;
import com.it342g02.learnon.entity.User;
import com.it342g02.learnon.repository.QuizRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:learnon-content-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.default_schema=PUBLIC",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class LearningContentServiceTest {

    @Autowired
    private UserService userService;

    @Autowired
    private CourseService courseService;

    @Autowired
    private EnrollmentService enrollmentService;

    @Autowired
    private ModuleService moduleService;

    @Autowired
    private QuizService quizService;

    @Autowired
    private QuizRepository quizRepository;

    @Autowired
    private ProgressService progressService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void storesPdfAndGradesSingleAttemptOnlyAfterTheDeadline() throws Exception {
        String suffix = UUID.randomUUID().toString();
        User teacher = createUser("teacher-" + suffix + "@example.com");
        userService.changeRole(teacher.getEmail(), "TEACHER");
        User learner = createUser("learner-" + suffix + "@example.com");
        User otherLearner = createUser("other-learner-" + suffix + "@example.com");

        Course course = new Course();
        course.setTitle("Learning content course");
        course.setPublished(true);
        course = courseService.create(course, teacher.getEmail());
        Long courseId = course.getId();
        enrollmentService.enroll(learner.getId(), courseId, learner.getEmail());
        enrollmentService.enroll(otherLearner.getId(), courseId, otherLearner.getEmail());

        byte[] pdfContent = new byte[128 * 1024];
        byte[] signature = "%PDF-1.4 test".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(signature, 0, pdfContent, 0, signature.length);
        pdfContent[pdfContent.length - 1] = 42;
        MockMultipartFile pdf = new MockMultipartFile(
                "file",
                "lesson.pdf",
                "application/pdf",
                pdfContent);
        ModuleService.ModuleView module = moduleService.create(
                courseId, teacher.getEmail(), "Lesson one",
                com.it342g02.learnon.entity.ModuleType.PDF, null, pdf);
        assertArrayEquals(pdf.getBytes(),
                moduleService.getPdf(module.id(), learner.getEmail()).content());
        assertThrows(ResponseStatusException.class,
                () -> moduleService.list(courseId, createUser("other-" + suffix + "@example.com")
                        .getEmail()));

        QuizService.QuizView createdQuiz = quizService.create(
                courseId,
                teacher.getEmail(),
                new QuizService.QuizInput(
                        "Quiz one",
                        Instant.now().plusSeconds(120),
                        List.of(new QuizService.QuestionInput(
                                "Select the correct answer",
                                List.of("A", "B", "C", "D"),
                                2))));

        assertNull(quizService.get(createdQuiz.id(), learner.getEmail())
                .questions().get(0).correctChoice());
        assertEquals(1, progressService.getByUser(otherLearner.getId(), otherLearner.getEmail())
                .get(0).totalQuizzes());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> progressService.updateProgress(learner.getId(), courseId, 1, 2, teacher.getEmail()))
                .getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> quizService.delete(createdQuiz.id(), learner.getEmail())).getStatusCode());

        QuizService.AttemptView attempt =
                quizService.startAttempt(createdQuiz.id(), learner.getEmail());
        Long questionId = attempt.questions().get(0).id();
        QuizService.AttemptView saved = quizService.saveAnswers(
                createdQuiz.id(),
                learner.getEmail(),
                List.of(new QuizService.AnswerInput(questionId, 2)));
        assertFalse(saved.graded());
        assertNull(saved.questions().get(0).correctChoice());
        assertThrows(ResponseStatusException.class,
                () -> quizService.startAttempt(createdQuiz.id(), learner.getEmail()));

        ProgressService.ProgressView beforeDeadline =
                moduleService.setCompletion(module.id(), learner.getEmail(), true);
        assertEquals(0, beforeDeadline.completedQuizzes());
        assertEquals(50.0, beforeDeadline.completionPercentage());

        Quiz quiz = quizRepository.findById(createdQuiz.id()).orElseThrow();
        quiz.setDueAt(Instant.now().minusSeconds(1));
        quizRepository.save(quiz);

        ProgressService.ProgressView afterDeadline =
                progressService.getByUserAndCourse(learner.getId(), courseId, learner.getEmail());
        assertEquals(1, afterDeadline.completedQuizzes());
        assertEquals(100.0, afterDeadline.completionPercentage());
        List<ProgressService.ProgressView> courseProgress = progressService.getByCourse(courseId, teacher.getEmail());
        assertEquals(2, courseProgress.size());
        assertTrue(courseProgress.stream().allMatch(progress -> progress.totalQuizzes() == 1));
        assertEquals(0, courseProgress.stream()
                .filter(progress -> progress.user().getId().equals(otherLearner.getId()))
                .findFirst().orElseThrow().completedQuizzes());
        quizService.gradeDueAttempts();

        QuizService.AttemptView result =
                quizService.getAttempt(createdQuiz.id(), learner.getEmail());
        assertTrue(result.graded());
        assertEquals(1, result.score());
        assertEquals(1, result.totalQuestions());
        assertEquals(2, result.questions().get(0).correctChoice());
        assertTrue(result.questions().get(0).correct());
    }

    @Test
    void completionOrderingAndArchivePreserveLearningHistory() {
        String suffix = UUID.randomUUID().toString();
        User teacher = createUser("teacher-" + suffix + "@example.com");
        userService.changeRole(teacher.getEmail(), "TEACHER");
        User learner = createUser("learner-" + suffix + "@example.com");
        User outsider = createUser("outsider-" + suffix + "@example.com");
        Course course = new Course();
        course.setTitle("MVP course");
        course.setPublished(true);
        Long courseId = courseService.create(course, teacher.getEmail()).getId();
        var enrollment = enrollmentService.enroll(learner.getId(), courseId, learner.getEmail());
        var first = moduleService.create(courseId, teacher.getEmail(), "First",
                com.it342g02.learnon.entity.ModuleType.TEXT, "First lesson", null);
        var second = moduleService.create(courseId, teacher.getEmail(), "Second",
                com.it342g02.learnon.entity.ModuleType.TEXT, "Second lesson", null);
        assertEquals(first.id(), progressService.getByUserAndCourse(learner.getId(), courseId, learner.getEmail()).nextModuleId());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> moduleService.setCompletion(first.id(), outsider.getEmail(), true)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> moduleService.setCompletion(first.id(), teacher.getEmail(), true)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> moduleService.reorder(courseId, teacher.getEmail(), List.of(first.id(), first.id()))).getStatusCode());
        assertEquals(second.id(), moduleService.reorder(courseId, teacher.getEmail(), List.of(second.id(), first.id())).get(0).id());
        assertEquals(second.id(), moduleService.list(courseId, learner.getEmail()).get(0).id());
        var progress = moduleService.setCompletion(second.id(), learner.getEmail(), true);
        assertEquals(50, progress.completionPercentage());
        assertEquals(first.id(), progress.nextModuleId());
        assertEquals(1, moduleService.setCompletion(second.id(), learner.getEmail(), true).completedLessons());
        assertTrue(moduleService.list(courseId, learner.getEmail()).get(0).completed());
        assertEquals(0, moduleService.setCompletion(second.id(), learner.getEmail(), false).completedLessons());
        moduleService.setCompletion(second.id(), learner.getEmail(), true);
        assertEquals(HttpStatus.GONE, assertThrows(ResponseStatusException.class,
                () -> progressService.updateProgress(learner.getId(), courseId, 9, 10, learner.getEmail())).getStatusCode());

        courseService.archive(courseId, true, teacher.getEmail());
        assertTrue(courseService.getById(courseId, learner.getEmail()).isArchived());
        assertFalse(courseService.getPublishedCourses().stream().anyMatch(c -> c.getId().equals(courseId)));
        assertEquals(2, moduleService.list(courseId, learner.getEmail()).size());
        assertEquals(1, progressService.getByCourse(courseId, teacher.getEmail()).get(0).completedLessons());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> moduleService.setCompletion(first.id(), learner.getEmail(), true)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> moduleService.delete(first.id(), teacher.getEmail())).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> enrollmentService.enroll(outsider.getId(), courseId, outsider.getEmail())).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> courseService.archive(courseId, false, learner.getEmail())).getStatusCode());
        Course restored = courseService.archive(courseId, false, teacher.getEmail());
        assertFalse(restored.isPublished());
        assertFalse(restored.isArchived());
        moduleService.delete(second.id(), teacher.getEmail());
        assertEquals(0, progressService.getByUserAndCourse(learner.getId(), courseId, learner.getEmail()).completedLessons());
        moduleService.setCompletion(first.id(), learner.getEmail(), true);
        enrollmentService.cancel(enrollment.getId(), teacher.getEmail());
        enrollmentService.enroll(learner.getId(), courseId, teacher.getEmail());
        assertEquals(0, progressService.getByUserAndCourse(learner.getId(), courseId, learner.getEmail()).completedLessons());
    }

    @Test
    void archiveWinsAgainstWaitingTeacherEnrollmentAndCancellation() throws Exception {
        String suffix = UUID.randomUUID().toString();
        User teacher = createUser("race-teacher-" + suffix + "@example.com");
        userService.changeRole(teacher.getEmail(), "TEACHER");
        User learner = createUser("race-learner-" + suffix + "@example.com");
        Course course = new Course();
        course.setTitle("Archive race");
        course.setPublished(true);
        Long courseId = courseService.create(course, teacher.getEmail()).getId();
        assertArchiveBlocks(courseId, teacher.getEmail(), () ->
                enrollmentService.enrollByEmail(teacher.getEmail(), courseId, learner.getEmail()));
        assertTrue(enrollmentService.getByCourse(courseId, teacher.getEmail()).isEmpty());
        courseService.archive(courseId, false, teacher.getEmail());
        var enrollment = enrollmentService.enrollByEmail(teacher.getEmail(), courseId, learner.getEmail());
        assertArchiveBlocks(courseId, teacher.getEmail(), () ->
                enrollmentService.cancel(enrollment.getId(), teacher.getEmail()));
        assertEquals(1, enrollmentService.getByCourse(courseId, teacher.getEmail()).size());
    }

    private void assertArchiveBlocks(Long courseId, String teacherEmail, Runnable mutation) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> archive = workers.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                courseService.archive(courseId, true, teacherEmail);
                locked.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Archive test timed out");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
            }));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            Future<?> waiting = workers.submit(mutation);
            assertThrows(TimeoutException.class, () -> waiting.get(250, TimeUnit.MILLISECONDS));
            release.countDown();
            archive.get(5, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> waiting.get(5, TimeUnit.SECONDS));
            assertInstanceOf(ResponseStatusException.class, failure.getCause());
            assertEquals(HttpStatus.CONFLICT, ((ResponseStatusException) failure.getCause()).getStatusCode());
        } finally {
            release.countDown();
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private User createUser(String email) {
        User user = new User();
        user.setFirstName("Test");
        user.setLastName("Account");
        user.setEmail(email);
        user.setPassword("test-password");
        return userService.create(user);
    }
}
