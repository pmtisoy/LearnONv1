package com.it342g02.learnon.demo;

import com.it342g02.learnon.entity.Course;
import com.it342g02.learnon.entity.CourseModule;
import com.it342g02.learnon.entity.ModuleType;
import com.it342g02.learnon.entity.Quiz;
import com.it342g02.learnon.entity.User;
import com.it342g02.learnon.repository.CourseModuleRepository;
import com.it342g02.learnon.repository.CourseRepository;
import com.it342g02.learnon.repository.EnrollmentRepository;
import com.it342g02.learnon.repository.QuizAttemptRepository;
import com.it342g02.learnon.repository.QuizRepository;
import com.it342g02.learnon.repository.UserRepository;
import com.it342g02.learnon.service.CourseService;
import com.it342g02.learnon.service.EnrollmentService;
import com.it342g02.learnon.service.ModuleService;
import com.it342g02.learnon.service.QuizService;
import com.it342g02.learnon.service.UserService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
@Profile("demo")
public class DemoSeedService {
    static final String TEACHER_EMAIL = "demo.teacher@learnon.example";
    static final String MAYA_EMAIL = "demo.maya@learnon.example";
    static final String LUIS_EMAIL = "demo.luis@learnon.example";
    static final String COURSE_TITLE = "Your first website: HTML, CSS, and accessible links";
    static final String QUIZ_TITLE = "Web foundations checkpoint";
    static final List<String> LESSON_TITLES = List.of(
            "1. Give your page a meaningful structure",
            "2. Style and explore your first website",
            "3. Review your accessible page checklist");
    private static final List<ModuleType> LESSON_TYPES = List.of(ModuleType.TEXT, ModuleType.LINK, ModuleType.PDF);
    private static final String DESCRIPTION = "Build a small personal introduction page. Learn how HTML gives "
            + "content meaning, CSS controls presentation, and clear links help everyone navigate. "
            + "Read three short lessons, then check your understanding with a three-question quiz.";

    private final UserService users;
    private final CourseService courses;
    private final EnrollmentService enrollments;
    private final ModuleService modules;
    private final QuizService quizzes;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final CourseModuleRepository moduleRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final QuizRepository quizRepository;
    private final QuizAttemptRepository attemptRepository;

    public DemoSeedService(UserService users, CourseService courses, EnrollmentService enrollments,
            ModuleService modules, QuizService quizzes, UserRepository userRepository,
            CourseRepository courseRepository, CourseModuleRepository moduleRepository,
            EnrollmentRepository enrollmentRepository, QuizRepository quizRepository,
            QuizAttemptRepository attemptRepository) {
        this.users = users;
        this.courses = courses;
        this.enrollments = enrollments;
        this.modules = modules;
        this.quizzes = quizzes;
        this.userRepository = userRepository;
        this.courseRepository = courseRepository;
        this.moduleRepository = moduleRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.quizRepository = quizRepository;
        this.attemptRepository = attemptRepository;
    }

    /** All service writes join this transaction; any failure rolls back the entire seed. */
    @Transactional(rollbackFor = Exception.class)
    public Outcome seed(String password) {
        validatePassword(password);
        User teacher = userRepository.findByEmail(TEACHER_EMAIL).orElse(null);
        User maya = userRepository.findByEmail(MAYA_EMAIL).orElse(null);
        User luis = userRepository.findByEmail(LUIS_EMAIL).orElse(null);
        if (teacher != null || maya != null || luis != null) {
            if (teacher != null && maya != null && luis != null && isComplete(teacher, maya, luis)) {
                return Outcome.ALREADY_PRESENT;
            }
            throw new IllegalStateException("Demo email collision or incomplete demo dataset. "
                    + "No existing account will be adopted or changed. Start without the demo profile "
                    + "and inspect the data; see docs/DEMO.md.");
        }

        teacher = createUser(TEACHER_EMAIL, "Elena", "Santos", password);
        users.changeRole(teacher.getEmail(), "TEACHER");
        maya = createUser(MAYA_EMAIL, "Maya", "Reyes", password);
        luis = createUser(LUIS_EMAIL, "Luis", "Garcia", password);

        Course course = new Course();
        course.setTitle(COURSE_TITLE);
        course.setDescription(DESCRIPTION);
        course.setPublished(true);
        course = courses.create(course, teacher.getEmail());
        Long courseId = course.getId();
        enrollments.enroll(maya.getId(), courseId, teacher.getEmail());
        enrollments.enroll(luis.getId(), courseId, teacher.getEmail());

        ModuleService.ModuleView structure = modules.create(courseId, teacher.getEmail(), LESSON_TITLES.get(0),
                ModuleType.TEXT, "HTML describes the meaning of page content. Start with a page title, "
                        + "one main heading, a short introduction, and a list of your interests. Use headings "
                        + "in a logical order so readers can scan the page. A paragraph holds related sentences; "
                        + "a link takes the reader somewhere useful.\n\n"
                        + "Practice: draft a personal introduction with a heading, two paragraphs, and one link. "
                        + "Choose link text that describes its destination, such as 'Read the HTML guide'. "
                        + "Check that the page still makes sense before you add any styling.", null);
        ModuleService.ModuleView styling = modules.create(courseId, teacher.getEmail(), LESSON_TITLES.get(1),
                ModuleType.LINK, "https://developer.mozilla.org/en-US/docs/Learn_web_development/Getting_started/Your_first_website",
                null);
        ModuleService.ModuleView checklist = modules.create(courseId, teacher.getEmail(), LESSON_TITLES.get(2),
                ModuleType.PDF, null, new DemoLessonPdf());

        for (Long moduleId : List.of(structure.id(), styling.id(), checklist.id())) {
            modules.setCompletion(moduleId, maya.getEmail(), true);
        }
        modules.setCompletion(structure.id(), luis.getEmail(), true);

        QuizService.QuizView quiz = quizzes.create(courseId, teacher.getEmail(), new QuizService.QuizInput(
                QUIZ_TITLE, Instant.now().plus(Duration.ofDays(7)), List.of(
                        new QuizService.QuestionInput("What is the main purpose of HTML?",
                                List.of("Describe the meaning and structure of content", "Choose every color",
                                        "Store passwords", "Replace the browser"), 1),
                        new QuizService.QuestionInput("Which language usually controls page presentation?",
                                List.of("SQL", "CSS", "JSON", "HTTP"), 2),
                        new QuizService.QuestionInput("Which link text best describes its destination?",
                                List.of("Click here", "More", "Read the HTML guide", "This"), 3))));
        quizzes.startAttempt(quiz.id(), maya.getEmail());
        quizzes.submitAttempt(quiz.id(), maya.getEmail(), List.of(
                new QuizService.AnswerInput(quiz.questions().get(0).id(), 1),
                new QuizService.AnswerInput(quiz.questions().get(1).id(), 2),
                new QuizService.AnswerInput(quiz.questions().get(2).id(), 1)));

        courseRepository.flush();
        return Outcome.CREATED;
    }

    private static void validatePassword(String password) {
        if (password == null || password.isBlank() || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Set LEARNON_DEMO_PASSWORD in the process environment "
                    + "to a nonblank password of at least 8 characters and at most 72 UTF-8 bytes "
                    + "before starting the demo profile.");
        }
    }

    private User createUser(String email, String firstName, String lastName, String password) {
        User user = new User();
        user.setEmail(email);
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setPassword(password);
        return users.create(user);
    }

    /** Repository reads only: recognizing an old seed must not grade attempts or reset user changes. */
    private boolean isComplete(User teacher, User maya, User luis) {
        List<Course> candidates = courseRepository.findByTeacher_IdOrderByCreatedAtDesc(teacher.getId()).stream()
                .filter(course -> COURSE_TITLE.equals(course.getTitle()))
                .toList();
        if (candidates.size() != 1) {
            return false;
        }
        Long courseId = candidates.get(0).getId();
        List<CourseModule> lessons = moduleRepository.findByCourse_IdOrderByPositionAscIdAsc(courseId);
        for (int index = 0; index < LESSON_TITLES.size(); index++) {
            String title = LESSON_TITLES.get(index);
            ModuleType type = LESSON_TYPES.get(index);
            if (lessons.stream().noneMatch(module -> title.equals(module.getTitle()) && type == module.getType()
                    && (type != ModuleType.PDF || (module.getFileData() != null && module.getFileData().length > 0)))) {
                return false;
            }
        }
        if (!enrollmentRepository.existsByUser_IdAndCourse_Id(maya.getId(), courseId)
                || !enrollmentRepository.existsByUser_IdAndCourse_Id(luis.getId(), courseId)) {
            return false;
        }
        List<Quiz> checkpoints = quizRepository.findByCourse_IdOrderByDueAtAsc(courseId).stream()
                .filter(quiz -> QUIZ_TITLE.equals(quiz.getTitle()) && quiz.getQuestions().size() == 3).toList();
        return checkpoints.size() == 1 && attemptRepository
                .findByQuiz_IdAndLearner_Id(checkpoints.get(0).getId(), maya.getId())
                .filter(attempt -> attempt.getSubmittedAt() != null || attempt.getGradedAt() != null)
                .isPresent();
    }

    public enum Outcome { CREATED, ALREADY_PRESENT }
}
