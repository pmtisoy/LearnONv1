package com.it342g02.learnon.demo;

import com.it342g02.learnon.entity.Course;
import com.it342g02.learnon.entity.CourseModule;
import com.it342g02.learnon.entity.User;
import com.it342g02.learnon.repository.CourseModuleRepository;
import com.it342g02.learnon.repository.CourseRepository;
import com.it342g02.learnon.repository.ModuleCompletionRepository;
import com.it342g02.learnon.repository.QuizRepository;
import com.it342g02.learnon.repository.UserRepository;
import com.it342g02.learnon.service.CourseService;
import com.it342g02.learnon.service.EnrollmentService;
import com.it342g02.learnon.service.ModuleService;
import com.it342g02.learnon.service.ProgressService;
import com.it342g02.learnon.service.QuizService;
import com.it342g02.learnon.service.UserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doThrow;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:learnon-demo-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.default_schema=PUBLIC",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
}, showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("demo")
@Import({DemoSeedService.class, UserService.class, CourseService.class, EnrollmentService.class,
        ModuleService.class, ProgressService.class, QuizService.class, DemoSeedServiceTest.Passwords.class})
class DemoSeedServiceTest {
    // Generated per test process; this is not a usable default demo credential.
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final List<String> ENTITIES = List.of("User", "Course", "Enrollment", "CourseModule",
            "ModuleCompletion", "Quiz", "QuizQuestion", "QuizAttempt", "QuizAnswer", "Progress");

    @Autowired DemoSeedService seeds;
    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired CourseRepository courseRepository;
    @Autowired CourseModuleRepository moduleRepository;
    @Autowired ModuleCompletionRepository completionRepository;
    @Autowired QuizRepository quizRepository;
    @Autowired ModuleService modules;
    @Autowired ProgressService progress;
    @Autowired PasswordEncoder passwords;
    @Autowired EntityManager entityManager;
    @MockitoSpyBean QuizService quizzes;

    @Test
    void seedsTwiceWithoutDuplicatingAnyRowsOrChangingExistingUsers() {
        User existing = createUser("existing@learnon.example");
        String existingHash = existing.getPassword();
        Long existingId = existing.getId();
        assertEquals(DemoSeedService.Outcome.CREATED, seeds.seed(PASSWORD));
        entityManager.flush();
        List<Long> counts = rowCounts();
        assertEquals(List.of(4L, 1L, 2L, 3L, 4L, 1L, 3L, 1L, 3L, 0L), counts);
        User teacher = userRepository.findByEmail(DemoSeedService.TEACHER_EMAIL).orElseThrow();
        String teacherHash = teacher.getPassword();
        assertTrue(passwords.matches(PASSWORD, teacherHash));
        assertEquals("TEACHER", teacher.getRole());
        Course course = courseRepository.findByTeacher_IdOrderByCreatedAtDesc(teacher.getId()).get(0);
        assertTrue(course.isPublished());
        List<CourseModule> lessons = moduleRepository.findByCourse_IdOrderByPositionAscIdAsc(course.getId());
        assertEquals(DemoSeedService.LESSON_TITLES, lessons.stream().map(CourseModule::getTitle).toList());
        assertTrue(lessons.get(0).getPosition() < lessons.get(1).getPosition());
        assertTrue(lessons.get(1).getPosition() < lessons.get(2).getPosition());
        assertArrayEquals(new DemoLessonPdf().getBytes(),
                modules.getPdf(lessons.get(2).getId(), DemoSeedService.LUIS_EMAIL).content());

        User maya = userRepository.findByEmail(DemoSeedService.MAYA_EMAIL).orElseThrow();
        User luis = userRepository.findByEmail(DemoSeedService.LUIS_EMAIL).orElseThrow();
        assertEquals(3, completionRepository.findCompletedModuleIds(maya.getId(), course.getId()).size());
        assertEquals(1, completionRepository.findCompletedModuleIds(luis.getId(), course.getId()).size());
        assertEquals(100.0, progress.getByUserAndCourse(maya.getId(), course.getId(), maya.getEmail())
                .completionPercentage());
        assertEquals(25.0, progress.getByUserAndCourse(luis.getId(), course.getId(), luis.getEmail())
                .completionPercentage());
        Long quizId = quizRepository.findByCourse_IdOrderByDueAtAsc(course.getId()).get(0).getId();
        var attempt = quizzes.getAttempt(quizId, maya.getEmail());
        assertTrue(attempt.submitted());
        assertFalse(attempt.graded());
        assertNull(attempt.score());
        assertTrue(attempt.questions().stream().allMatch(question -> question.correctChoice() == null));

        // Role switching and an unrelated user's data must survive a repeat seed.
        users.changeRole(teacher.getEmail(), "LEARNER");
        assertEquals(DemoSeedService.Outcome.ALREADY_PRESENT, seeds.seed(UUID.randomUUID().toString()));
        entityManager.flush();
        entityManager.clear();
        assertEquals(counts, rowCounts());
        User preserved = userRepository.findById(existingId).orElseThrow();
        assertEquals(existingHash, preserved.getPassword());
        assertEquals("Existing", preserved.getFirstName());
        assertEquals("LEARNER", preserved.getRole());
        teacher = userRepository.findByEmail(DemoSeedService.TEACHER_EMAIL).orElseThrow();
        assertEquals(teacherHash, teacher.getPassword());
        assertEquals("LEARNER", teacher.getRole());
    }

    @Test
    void refusesAPartialEmailCollisionWithoutAdoptingOrPromotingTheAccount() {
        User existing = createUser(DemoSeedService.TEACHER_EMAIL);
        entityManager.flush();
        String originalHash = existing.getPassword();
        List<Long> before = rowCounts();
        assertThrows(IllegalStateException.class, () -> seeds.seed(PASSWORD));
        assertEquals(before, rowCounts());
        assertEquals(originalHash, existing.getPassword());
        assertEquals("LEARNER", existing.getRole());
        assertEquals("Existing", existing.getFirstName());
    }

    @Test
    void refusesThreeExistingAccountsWithoutACompleteDemoCourse() {
        createUser(DemoSeedService.TEACHER_EMAIL);
        createUser(DemoSeedService.MAYA_EMAIL);
        createUser(DemoSeedService.LUIS_EMAIL);
        entityManager.flush();
        List<Long> before = rowCounts();
        assertThrows(IllegalStateException.class, () -> seeds.seed(PASSWORD));
        assertEquals(before, rowCounts());
        assertTrue(userRepository.findAll().stream().allMatch(user -> user.getRole().equals("LEARNER")));
    }

    @Test
    void refusesIncompleteContentWithoutRepairingOrDuplicatingIt() {
        seeds.seed(PASSWORD);
        CourseModule lesson = moduleRepository.findAll().get(0);
        lesson.setTitle("Edited during the demonstration");
        entityManager.flush();
        List<Long> before = rowCounts();
        assertThrows(IllegalStateException.class, () -> seeds.seed(PASSWORD));
        assertEquals(before, rowCounts());
        assertEquals("Edited during the demonstration", lesson.getTitle());
    }

    @Test
    void missingBlankShortOrOversizedPasswordDoesNotWriteAnything() {
        for (String invalid : new String[]{null, "", "        ", "short", "x".repeat(73), "\u00e9".repeat(37)}) {
            IllegalStateException failure = assertThrows(IllegalStateException.class, () -> seeds.seed(invalid));
            assertTrue(failure.getMessage().contains("LEARNON_DEMO_PASSWORD"));
            assertTrue(rowCounts().stream().allMatch(count -> count == 0));
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void lateFailureRollsBackAccountsContentEnrollmentAndCompletion() {
        List<Long> before = rowCounts();
        doThrow(new IllegalStateException("Simulated submission failure"))
                .when(quizzes).submitAttempt(anyLong(), eq(DemoSeedService.MAYA_EMAIL), anyList());
        assertThrows(IllegalStateException.class, () -> seeds.seed(PASSWORD));
        assertEquals(before, rowCounts());
        assertFalse(userRepository.existsByEmail(DemoSeedService.TEACHER_EMAIL));
    }

    private User createUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setFirstName("Existing");
        user.setLastName("Account");
        user.setPassword(UUID.randomUUID().toString());
        return users.create(user);
    }

    private List<Long> rowCounts() {
        return ENTITIES.stream().map(entity -> entityManager
                .createQuery("select count(e) from " + entity + " e", Long.class).getSingleResult()).toList();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Passwords {
        @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(4); }
    }
}
