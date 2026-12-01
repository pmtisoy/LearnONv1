package com.it342g02.learnon.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.it342g02.learnon.entity.*;
import com.it342g02.learnon.repository.QuizRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.MediaType.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:learnon-quiz-submission;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.default_schema=PUBLIC",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "learnon.quiz.grading-interval-ms=3600000"
})
@AutoConfigureMockMvc
class QuizSubmissionTest {
    @Autowired UserService users;
    @Autowired CourseService courses;
    @Autowired EnrollmentService enrollments;
    @Autowired QuizService quizzes;
    @Autowired QuizRepository quizRepository;
    @Autowired CourseResultsService results;
    @Autowired ProgressService progress;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Value("${spring.jpa.properties.hibernate.default_schema}") String databaseSchema;

    @Test
    void repeatedAutosaveUpdatesExistingRowsAndRemovesOmittedAnswers() {
        Fixture f = fixture();
        var started = quizzes.startAttempt(f.quizId(), f.learner());
        quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(1, 2));
        Long originalId = answerId(started.id(), f.firstQuestion());
        for (int choice : List.of(2, 3, 4, 1)) {
            var saved = quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(choice, 3));
            assertEquals(choice, saved.questions().get(0).selectedChoice());
            assertEquals(originalId, answerId(started.id(), f.firstQuestion()));
            assertNull(saved.score());
            assertNull(saved.questions().get(0).correctChoice());
        }
        quizzes.saveAnswers(f.quizId(), f.learner(), List.of(new QuizService.AnswerInput(f.firstQuestion(), 2)));
        assertNull(quizzes.getAttempt(f.quizId(), f.learner()).questions().get(1).selectedChoice());
        quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(2, 3));
        assertEquals(originalId, answerId(started.id(), f.firstQuestion()));
        quizzes.saveAnswers(f.quizId(), f.learner(), List.of());
        assertTrue(quizzes.getAttempt(f.quizId(), f.learner()).questions().stream()
                .allMatch(q -> q.selectedChoice() == null));
    }

    @Test
    void submitAtomicallyReplacesSnapshotIsIdempotentAndHidesResultsUntilDue() {
        Fixture f = fixture();
        quizzes.startAttempt(f.quizId(), f.learner());
        quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(1, 1));
        var submitted = quizzes.submitAttempt(f.quizId(), f.learner(),
                List.of(new QuizService.AnswerInput(f.firstQuestion(), 2)));
        assertTrue(submitted.submitted());
        assertNotNull(submitted.submittedAt());
        assertEquals("SUBMITTED", submitted.status());
        assertFalse(submitted.graded());
        assertNull(submitted.score());
        assertNull(submitted.totalQuestions());
        assertEquals(2, submitted.questions().get(0).selectedChoice());
        assertNull(submitted.questions().get(1).selectedChoice());
        assertTrue(submitted.questions().stream().allMatch(q -> q.correctChoice() == null && q.correct() == null));
        var retried = quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(4, 4));
        assertEquals(submitted.submittedAt(), retried.submittedAt());
        assertEquals(submitted.questions(), retried.questions());
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(4, 4)));
        var summary = quizzes.list(f.courseId(), f.learner()).get(0);
        assertTrue(summary.submitted());
        assertEquals("SUBMITTED", summary.status());
        assertNull(summary.score());
        assertEquals(1, progress.getByUserAndCourse(f.learnerId(), f.courseId(), f.learner()).completedQuizzes());

        expire(f.quizId());
        quizzes.gradeDueAttempts();
        var graded = quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(4, 4));
        assertEquals("GRADED", graded.status());
        assertEquals(1, graded.score());
        assertEquals(2, graded.totalQuestions());
        assertEquals(2, graded.questions().get(0).correctChoice());
        assertEquals(submitted.submittedAt(), graded.submittedAt());
    }

    @Test
    void invalidSnapshotsRollBackWithoutClearingSavedAnswersOrSubmitting() {
        Fixture f = fixture();
        quizzes.startAttempt(f.quizId(), f.learner());
        quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(1, 1));
        List<List<QuizService.AnswerInput>> invalid = Arrays.asList(
                null, Arrays.asList((QuizService.AnswerInput) null),
                List.of(new QuizService.AnswerInput(null, 1)),
                List.of(new QuizService.AnswerInput(f.firstQuestion(), null)),
                List.of(new QuizService.AnswerInput(f.firstQuestion(), 5)),
                List.of(new QuizService.AnswerInput(f.firstQuestion(), 0)),
                List.of(new QuizService.AnswerInput(-1L, 2)),
                List.of(new QuizService.AnswerInput(f.firstQuestion(), 2),
                        new QuizService.AnswerInput(f.firstQuestion(), 3)));
        for (var answers : invalid) {
            assertStatus(HttpStatus.BAD_REQUEST, () -> quizzes.saveAnswers(f.quizId(), f.learner(), answers));
            assertStatus(HttpStatus.BAD_REQUEST, () -> quizzes.submitAttempt(f.quizId(), f.learner(), answers));
            var unchanged = quizzes.getAttempt(f.quizId(), f.learner());
            assertFalse(unchanged.submitted());
            assertEquals(1, unchanged.questions().get(0).selectedChoice());
            assertEquals(1, unchanged.questions().get(1).selectedChoice());
        }
    }

    @Test
    void deadlineClosesUnsubmittedAttemptsAndNeverAcceptsLateFinalAnswers() {
        Fixture f = fixture();
        quizzes.startAttempt(f.quizId(), f.learner());
        quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(1, 3));
        expire(f.quizId());
        assertStatus(HttpStatus.GONE, () -> quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(2, 3)));
        var graded = quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(2, 3));
        assertEquals("GRADED", graded.status());
        assertEquals(1, graded.score());
        assertFalse(graded.submitted());
        assertNull(graded.submittedAt());
        assertEquals("MISSED", quizzes.list(f.courseId(), f.secondLearner()).get(0).status());
    }

    @Test
    void archivedCoursesBlockQuizMutationsButAllowReadingAndDeadlineGrading() {
        Fixture f = fixture();
        quizzes.startAttempt(f.quizId(), f.learner());
        courses.archive(f.courseId(), true, f.teacher());
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.create(f.courseId(), f.teacher(), quizInput()));
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.update(f.quizId(), f.teacher(), quizInput()));
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.delete(f.quizId(), f.teacher()));
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.startAttempt(f.quizId(), f.secondLearner()));
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.saveAnswers(f.quizId(), f.learner(), f.answers(2, 3)));
        assertStatus(HttpStatus.CONFLICT, () -> quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(2, 3)));
        assertNotNull(quizzes.get(f.quizId(), f.learner()));
        assertEquals("IN_PROGRESS", quizzes.getAttempt(f.quizId(), f.learner()).status());
        expire(f.quizId());
        assertEquals("GRADED", quizzes.getAttempt(f.quizId(), f.learner()).status());
        assertEquals(2, results.getByCourse(f.courseId(), f.teacher()).learners().size());
    }

    @Test
    void teacherResultsIncludeEveryEnrolledLearnerAndHideScoresUntilDue() {
        Fixture f = fixture();
        quizzes.startAttempt(f.quizId(), f.learner());
        quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(2, 3));
        var before = results.getByCourse(f.courseId(), f.teacher());
        assertEquals(f.courseId(), before.courseId());
        assertEquals(1, before.quizzes().size());
        assertEquals(2, before.quizzes().get(0).questionCount());
        assertEquals(2, before.learners().size());
        var submitted = before.learners().stream().filter(l -> l.userId().equals(f.learnerId())).findFirst().orElseThrow();
        assertEquals(f.learner(), submitted.email());
        assertEquals("Learner", submitted.firstName());
        assertEquals(100.0, submitted.completionPercentage());
        assertEquals("SUBMITTED", submitted.quizResults().get(0).status());
        assertNull(submitted.quizResults().get(0).score());
        assertNotNull(submitted.quizResults().get(0).submittedAt());
        assertEquals("NOT_STARTED", before.learners().stream().filter(l -> !l.userId().equals(f.learnerId()))
                .findFirst().orElseThrow().quizResults().get(0).status());
        expire(f.quizId());
        var after = results.getByCourse(f.courseId(), f.teacher());
        var graded = after.learners().stream().filter(l -> l.userId().equals(f.learnerId())).findFirst().orElseThrow();
        assertEquals("GRADED", graded.quizResults().get(0).status());
        assertEquals(2, graded.quizResults().get(0).score());
        assertEquals("MISSED", after.learners().stream().filter(l -> !l.userId().equals(f.learnerId()))
                .findFirst().orElseThrow().quizResults().get(0).status());
    }

    @Test
    void submitAndResultsEndpointsRequireCorrectUserAndCsrf() throws Exception {
        Fixture f = fixture();
        String outsider = user("Outsider", false).getEmail();
        String otherTeacher = user("Other teacher", true).getEmail();
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.startAttempt(f.quizId(), outsider));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.startAttempt(f.quizId(), f.teacher()));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.submitAttempt(f.quizId(), outsider, f.answers(2, 3)));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.saveAnswers(f.quizId(), outsider, f.answers(2, 3)));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.getAttempt(f.quizId(), outsider));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.update(f.quizId(), otherTeacher, quizInput()));
        assertStatus(HttpStatus.FORBIDDEN, () -> quizzes.delete(f.quizId(), otherTeacher));
        quizzes.startAttempt(f.quizId(), f.learner());
        var learnerSession = login(f.learner());
        var csrf = csrf(learnerSession);
        String path = "/api/quizzes/" + f.quizId() + "/attempt/submit";
        mvc.perform(post(path).session(learnerSession).contentType(APPLICATION_JSON).content("{\"answers\":[]}"))
                .andExpect(status().isForbidden());
        for (String malformed : List.of("{}", "{\"answers\":null}", "{\"answers\":[null]}", "null")) {
            mvc.perform(post(path).session(learnerSession).cookie(csrfCookie(csrf))
                            .header(csrf.path("headerName").asText(), csrf.path("token").asText())
                            .contentType(APPLICATION_JSON).content(malformed))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(path).session(learnerSession).cookie(csrfCookie(csrf))
                        .header(csrf.path("headerName").asText(), csrf.path("token").asText())
                        .contentType(APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of("answers", f.answers(2, 3)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.submitted").value(true)).andExpect(jsonPath("$.score").isEmpty());
        String resultsPath = "/api/courses/" + f.courseId() + "/results";
        mvc.perform(get(resultsPath)).andExpect(status().isUnauthorized());
        mvc.perform(get(resultsPath).session(learnerSession)).andExpect(status().isForbidden());
        mvc.perform(get(resultsPath).session(login(otherTeacher))).andExpect(status().isForbidden());
        mvc.perform(get(resultsPath).session(login(f.teacher()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.learners.length()").value(2))
                .andExpect(jsonPath("$.learners[0].password").doesNotExist());
    }

    @Test
    void concurrentStartsAndSubmissionsSerializeWithoutDuplicateRows() throws Exception {
        Fixture f = fixture();
        List<HttpStatus> starts = race(
                () -> outcome(() -> quizzes.startAttempt(f.quizId(), f.learner())),
                () -> outcome(() -> quizzes.startAttempt(f.quizId(), f.learner())));
        assertEquals(1, starts.stream().filter(s -> s == HttpStatus.OK).count());
        assertEquals(1, starts.stream().filter(s -> s == HttpStatus.CONFLICT).count());
        var submissions = race(
                () -> quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(2, 3)),
                () -> quizzes.submitAttempt(f.quizId(), f.learner(), f.answers(1, 4)));
        assertEquals(submissions.get(0).submittedAt(), submissions.get(1).submittedAt());
        assertEquals(submissions.get(0).questions(), submissions.get(1).questions());
        assertEquals(2, quizzes.getAttempt(f.quizId(), f.learner()).questions().stream()
                .filter(q -> q.selectedChoice() != null).count());
    }

    private Long answerId(Long attemptId, Long questionId) {
        return jdbc.queryForObject("select id from " + databaseSchema + ".quiz_answers where attempt_id=? and question_id=?",
                Long.class, attemptId, questionId);
    }

    private void expire(Long quizId) {
        Quiz quiz = quizRepository.findById(quizId).orElseThrow();
        quiz.setDueAt(Instant.now().minusSeconds(60));
        quizRepository.saveAndFlush(quiz);
    }

    private Fixture fixture() {
        User teacher = user("Teacher", true);
        User learner = user("Learner", false);
        User second = user("Second", false);
        Course course = new Course();
        course.setTitle("Quiz submission course");
        course.setPublished(true);
        course = courses.create(course, teacher.getEmail());
        enrollments.enroll(learner.getId(), course.getId(), learner.getEmail());
        enrollments.enroll(second.getId(), course.getId(), second.getEmail());
        var quiz = quizzes.create(course.getId(), teacher.getEmail(), quizInput());
        return new Fixture(course.getId(), quiz.id(), quiz.questions().get(0).id(), quiz.questions().get(1).id(),
                teacher.getEmail(), learner.getEmail(), learner.getId(), second.getEmail());
    }

    private QuizService.QuizInput quizInput() {
        return new QuizService.QuizInput("Two questions", Instant.now().plusSeconds(86400), List.of(
                new QuizService.QuestionInput("First?", List.of("A", "B", "C", "D"), 2),
                new QuizService.QuestionInput("Second?", List.of("A", "B", "C", "D"), 3)));
    }

    private User user(String firstName, boolean teacher) {
        User user = new User();
        user.setFirstName(firstName);
        user.setLastName("Tester");
        user.setEmail(UUID.randomUUID() + "@quiz.example.com");
        user.setPassword("quiz-test-password");
        user = users.create(user);
        if (teacher) users.changeRole(user.getEmail(), "TEACHER");
        return user;
    }

    private MockHttpSession login(String email) throws Exception {
        var csrf = csrf(null);
        return (MockHttpSession) mvc.perform(post("/api/auth/login").cookie(csrfCookie(csrf))
                        .header(csrf.path("headerName").asText(), csrf.path("token").asText())
                        .contentType(APPLICATION_FORM_URLENCODED).param("email", email).param("password", "quiz-test-password"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private JsonNode csrf(MockHttpSession session) throws Exception {
        var request = get("/api/auth/csrf");
        if (session != null) request.session(session);
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private Cookie csrfCookie(JsonNode csrf) { return new Cookie("XSRF-TOKEN", csrf.path("token").asText()); }

    private void assertStatus(HttpStatus status, Runnable operation) {
        assertEquals(status, assertThrows(ResponseStatusException.class, operation::run).getStatusCode());
    }

    private HttpStatus outcome(Runnable operation) {
        try { operation.run(); return HttpStatus.OK; }
        catch (ResponseStatusException exception) { return HttpStatus.valueOf(exception.getStatusCode().value()); }
    }

    private <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try {
            var futures = List.of(executor.submit(() -> { ready.countDown(); go.await(); return first.call(); }),
                    executor.submit(() -> { ready.countDown(); go.await(); return second.call(); }));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            return List.of(futures.get(0).get(20, TimeUnit.SECONDS), futures.get(1).get(20, TimeUnit.SECONDS));
        } finally {
            go.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private record Fixture(Long courseId, Long quizId, Long firstQuestion, Long secondQuestion,
                           String teacher, String learner, Long learnerId, String secondLearner) {
        List<QuizService.AnswerInput> answers(int first, int second) {
            return List.of(new QuizService.AnswerInput(firstQuestion, first), new QuizService.AnswerInput(secondQuestion, second));
        }
    }
}
