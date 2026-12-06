package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.*;
import com.it342g02.learnon.repository.EnrollmentRepository;
import com.it342g02.learnon.repository.QuizAttemptRepository;
import com.it342g02.learnon.repository.QuizRepository;
import com.it342g02.learnon.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@Transactional
public class QuizService {

    private final QuizRepository quizRepository;
    private final QuizAttemptRepository attemptRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;

    public QuizService(
            QuizRepository quizRepository,
            QuizAttemptRepository attemptRepository,
            EnrollmentRepository enrollmentRepository,
            UserRepository userRepository,
            CourseService courseService) {
        this.quizRepository = quizRepository;
        this.attemptRepository = attemptRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.userRepository = userRepository;
        this.courseService = courseService;
    }

    public QuizView create(Long courseId, String email, QuizInput input) {
        Course course = courseService.requireActiveTeacherOwnedCourse(courseId, email);
        Quiz quiz = new Quiz();
        quiz.setCourse(course);
        updateQuizContent(quiz, input);
        return toView(quizRepository.save(quiz), true);
    }

    public QuizView update(Long quizId, String email, QuizInput input) {
        Quiz quiz = lockQuiz(quizId);
        courseService.requireActiveTeacherOwnedCourse(quiz.getCourse().getId(), email);
        ensureEditable(quiz);
        updateQuizContent(quiz, input);
        return toView(quizRepository.save(quiz), true);
    }

    public void delete(Long quizId, String email) {
        Quiz quiz = lockQuiz(quizId);
        courseService.requireActiveTeacherOwnedCourse(quiz.getCourse().getId(), email);
        if (attemptRepository.existsByQuiz_Id(quizId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "A quiz with learner attempts cannot be deleted.");
        }
        quizRepository.delete(quiz);
    }

    public List<QuizSummary> list(Long courseId, String email) {
        User user = findUser(email);
        boolean teacher = "TEACHER".equals(user.getRole());
        if (teacher) {
            courseService.requireTeacherOwnedCourse(courseId, email);
        } else {
            requireLearnerEnrollment(user, courseId);
            courseService.lockCourse(courseId);
        }
        return quizRepository.findByCourse_IdOrderByDueAtAsc(courseId)
                .stream()
                .map(quiz -> summary(quiz, user, teacher))
                .toList();
    }

    @Transactional(readOnly = true)
    public QuizView get(Long quizId, String email) {
        Quiz quiz = findQuiz(quizId);
        User user = findUser(email);
        boolean teacher = "TEACHER".equals(user.getRole());
        if (teacher) {
            courseService.requireTeacherOwnedCourse(quiz.getCourse().getId(), email);
        } else {
            requireLearnerEnrollment(user, quiz.getCourse().getId());
        }
        return toView(quiz, teacher);
    }

    public AttemptView startAttempt(Long quizId, String email) {
        Quiz quiz = lockQuiz(quizId);
        User learner = requireLearner(quiz.getCourse().getId(), email);
        courseService.requireActive(quiz.getCourse());
        if (!Instant.now().isBefore(quiz.getDueAt())) {
            throw new ResponseStatusException(HttpStatus.GONE, "The quiz deadline has passed.");
        }
        if (attemptRepository.existsByQuiz_IdAndLearner_Id(quizId, learner.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "You have already started your one attempt.");
        }

        QuizAttempt attempt = new QuizAttempt();
        attempt.setQuiz(quiz);
        attempt.setLearner(learner);
        return toAttemptView(attemptRepository.save(attempt));
    }

    public AttemptView getAttempt(Long quizId, String email) {
        Quiz quiz = lockQuiz(quizId);
        User learner = requireLearner(quiz.getCourse().getId(), email);
        QuizAttempt attempt = findAttempt(quizId, learner.getId());
        gradeIfDue(attempt);
        return toAttemptView(attempt);
    }

    public AttemptView saveAnswers(Long quizId, String email, List<AnswerInput> inputs) {
        Quiz quiz = lockQuiz(quizId);
        User learner = requireLearner(quiz.getCourse().getId(), email);
        courseService.requireActive(quiz.getCourse());
        QuizAttempt attempt = findAttempt(quizId, learner.getId());
        if (attempt.getSubmittedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This attempt has already been submitted.");
        }
        gradeIfDue(attempt);
        if (attempt.getGradedAt() != null) {
            return toAttemptView(attempt);
        }

        replaceAnswers(attempt, inputs);
        return toAttemptView(attemptRepository.save(attempt));
    }

    public AttemptView submitAttempt(Long quizId, String email, List<AnswerInput> inputs) {
        Quiz quiz = lockQuiz(quizId);
        User learner = requireLearner(quiz.getCourse().getId(), email);
        courseService.requireActive(quiz.getCourse());
        QuizAttempt attempt = findAttempt(quizId, learner.getId());
        if (attempt.getSubmittedAt() != null) {
            gradeIfDue(attempt);
            return toAttemptView(attempt);
        }
        if (attempt.getGradedAt() != null || !Instant.now().isBefore(quiz.getDueAt())) {
            throw new ResponseStatusException(HttpStatus.GONE, "The quiz deadline has passed.");
        }
        replaceAnswers(attempt, inputs);
        // Both PostgreSQL and H2 persist timestamps at microsecond precision.
        attempt.setSubmittedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        return toAttemptView(attemptRepository.save(attempt));
    }

    private void replaceAnswers(QuizAttempt attempt, List<AnswerInput> inputs) {
        if (inputs == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An answers array is required.");
        }
        Quiz quiz = attempt.getQuiz();
        Map<Long, QuizQuestion> questionsById = new HashMap<>();
        quiz.getQuestions().forEach(question -> questionsById.put(question.getId(), question));
        Set<Long> answeredQuestionIds = new HashSet<>();
        List<QuizAnswer> answers = new ArrayList<>();

        for (AnswerInput input : inputs) {
            if (input == null || input.questionId() == null
                    || input.selectedChoice() == null
                    || input.selectedChoice() < 1 || input.selectedChoice() > 6
                    || !answeredQuestionIds.add(input.questionId())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Select one of the available choices for each question.");
            }
            QuizQuestion question = questionsById.get(input.questionId());
            if (question == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "An answer references a question outside this quiz.");
            }
            if (input.selectedChoice() > question.getChoices().size()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The selected choice does not exist for this question.");
            }
            QuizAnswer answer = new QuizAnswer();
            answer.setQuestion(question);
            answer.setSelectedChoice(input.selectedChoice());
            answers.add(answer);
        }

        attempt.replaceAnswers(answers);
    }

    @Scheduled(fixedDelayString = "${learnon.quiz.grading-interval-ms:30000}")
    public void gradeDueAttempts() {
        // Acquire course locks in a stable order, before reading any attempt state.
        for (Long courseId : attemptRepository.findCourseIdsWithDueAttempts(Instant.now())) {
            courseService.lockCourse(courseId);
            gradeAndGetCourseAttempts(courseId);
        }
    }

    /** Caller must hold the course lock for the surrounding transaction. */
    List<QuizAttempt> gradeAndGetCourseAttempts(Long courseId) {
        List<QuizAttempt> attempts = attemptRepository.findByQuiz_Course_Id(courseId);
        attempts.forEach(this::gradeIfDue);
        return attempts;
    }

    private void gradeIfDue(QuizAttempt attempt) {
        if (attempt.getGradedAt() == null
                && !Instant.now().isBefore(attempt.getQuiz().getDueAt())) {
            grade(attempt);
        }
    }

    private void grade(QuizAttempt attempt) {
        if (attempt.getGradedAt() != null) {
            return;
        }
        Map<Long, Integer> selectedByQuestion = new HashMap<>();
        attempt.getAnswers().forEach(answer ->
                selectedByQuestion.put(answer.getQuestion().getId(), answer.getSelectedChoice()));
        int score = 0;
        for (QuizQuestion question : attempt.getQuiz().getQuestions()) {
            if (Objects.equals(
                    selectedByQuestion.get(question.getId()), question.getCorrectChoice())) {
                score++;
            }
        }
        attempt.setScore(score);
        attempt.setTotalQuestions(attempt.getQuiz().getQuestions().size());
        attempt.setGradedAt(Instant.now());
        attemptRepository.save(attempt);
    }

    private void updateQuizContent(Quiz quiz, QuizInput input) {
        if (input == null || input.title() == null || input.title().isBlank()
                || input.title().trim().length() > 150) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A quiz title of at most 150 characters is required.");
        }
        if (input.dueAt() == null || !input.dueAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The quiz due date must be in the future.");
        }
        if (input.questions() == null || input.questions().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A quiz must contain at least one question.");
        }

        List<QuizQuestion> questions = new ArrayList<>();
        for (QuestionInput questionInput : input.questions()) {
            if (questionInput == null
                    || questionInput.prompt() == null
                    || questionInput.prompt().isBlank()
                    || questionInput.choices() == null
                    || questionInput.choices().size() < 2 || questionInput.choices().size() > 6
                    || questionInput.choices().stream().anyMatch(choice -> choice != null && choice.trim().length() > 500)
                    || questionInput.correctChoice() == null
                    || questionInput.correctChoice() < 1
                    || questionInput.correctChoice() > questionInput.choices().size()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Each question needs text, two to six choices, and one populated correct choice.");
            }
            List<String> choices = new ArrayList<>();
            int correct = 0;
            for (int i = 0; i < questionInput.choices().size(); i++) {
                String choice = questionInput.choices().get(i);
                if (choice != null && !choice.isBlank()) {
                    choices.add(choice.trim());
                    if (i + 1 == questionInput.correctChoice()) correct = choices.size();
                }
            }
            if (choices.size() < 2 || correct == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Populate at least two choices and select a nonblank correct answer.");
            }
            QuizQuestion question = new QuizQuestion();
            question.setPrompt(questionInput.prompt().trim());
            question.setChoice1(choices.get(0));
            question.setChoice2(choices.get(1));
            question.setChoice3(choices.size() > 2 ? choices.get(2) : null);
            question.setChoice4(choices.size() > 3 ? choices.get(3) : null);
            question.setChoice5(choices.size() > 4 ? choices.get(4) : null);
            question.setChoice6(choices.size() > 5 ? choices.get(5) : null);
            question.setCorrectChoice(correct);
            questions.add(question);
        }

        quiz.setTitle(input.title().trim());
        quiz.setDueAt(input.dueAt());
        quiz.replaceQuestions(questions);
    }

    private void ensureEditable(Quiz quiz) {
        if (attemptRepository.existsByQuiz_Id(quiz.getId())
                || !Instant.now().isBefore(quiz.getDueAt())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "A quiz cannot be changed after an attempt or its deadline.");
        }
    }

    private QuizSummary summary(Quiz quiz, User user, boolean teacher) {
        if (teacher) {
            return new QuizSummary(
                    quiz.getId(), quiz.getTitle(), quiz.getDueAt(), quiz.getQuestions().size(),
                    false, false, null, null, false, null, status(quiz, null));
        }
        Optional<QuizAttempt> attempt = attemptRepository
                .findByQuiz_IdAndLearner_Id(quiz.getId(), user.getId());
        attempt.ifPresent(this::gradeIfDue);
        QuizAttempt value = attempt.orElse(null);
        return new QuizSummary(
                quiz.getId(),
                quiz.getTitle(),
                quiz.getDueAt(),
                quiz.getQuestions().size(),
                value != null,
                resultsVisible(quiz, value),
                resultsVisible(quiz, value) ? value.getScore() : null,
                resultsVisible(quiz, value) ? value.getTotalQuestions() : null,
                value != null && value.getSubmittedAt() != null,
                value == null ? null : value.getSubmittedAt(),
                status(quiz, value));
    }

    private QuizView toView(Quiz quiz, boolean includeCorrectAnswers) {
        return new QuizView(
                quiz.getId(),
                quiz.getTitle(),
                quiz.getDueAt(),
                quiz.getQuestions().stream()
                        .map(question -> questionView(question, null, includeCorrectAnswers, null))
                        .toList());
    }

    private AttemptView toAttemptView(QuizAttempt attempt) {
        Map<Long, QuizAnswer> answersByQuestion = new HashMap<>();
        attempt.getAnswers().forEach(answer ->
                answersByQuestion.put(answer.getQuestion().getId(), answer));
        boolean revealAnswers = resultsVisible(attempt.getQuiz(), attempt);
        List<QuestionView> questions = attempt.getQuiz().getQuestions().stream()
                .map(question -> {
                    QuizAnswer answer = answersByQuestion.get(question.getId());
                    Integer selected = answer == null ? null : answer.getSelectedChoice();
                    return questionView(question, selected, revealAnswers, selected);
                })
                .toList();
        return new AttemptView(
                attempt.getId(),
                attempt.getQuiz().getId(),
                attempt.getQuiz().getTitle(),
                attempt.getQuiz().getDueAt(),
                attempt.getStartedAt(),
                revealAnswers,
                revealAnswers ? attempt.getScore() : null,
                revealAnswers ? attempt.getTotalQuestions() : null,
                questions,
                attempt.getSubmittedAt() != null,
                attempt.getSubmittedAt(),
                status(attempt.getQuiz(), attempt));
    }

    static boolean resultsVisible(Quiz quiz, QuizAttempt attempt) {
        return attempt != null && attempt.getGradedAt() != null && !Instant.now().isBefore(quiz.getDueAt());
    }

    static String status(Quiz quiz, QuizAttempt attempt) {
        if (attempt == null) {
            return Instant.now().isBefore(quiz.getDueAt()) ? "NOT_STARTED" : "MISSED";
        }
        if (resultsVisible(quiz, attempt)) return "GRADED";
        return attempt.getSubmittedAt() != null ? "SUBMITTED" : "IN_PROGRESS";
    }

    private QuestionView questionView(
            QuizQuestion question,
            Integer selectedChoice,
            boolean includeCorrectAnswer,
            Integer selectedForResult) {
        Integer correctChoice = includeCorrectAnswer ? question.getCorrectChoice() : null;
        Boolean correct = includeCorrectAnswer && selectedForResult != null
                ? Objects.equals(selectedForResult, question.getCorrectChoice())
                : null;
        return new QuestionView(
                question.getId(),
                question.getPrompt(),
                question.getChoices(),
                selectedChoice,
                correctChoice,
                correct);
    }

    private Quiz findQuiz(Long quizId) {
        return quizRepository.findById(quizId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Quiz not found: " + quizId));
    }

    private Quiz lockQuiz(Long quizId) {
        // Read only the FK first: loading the attempt/quiz before the lock could
        // leave stale state in the persistence context after a concurrent submit.
        Long courseId = attemptRepository.findCourseIdByQuizId(quizId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Quiz not found: " + quizId));
        courseService.lockCourse(courseId);
        return findQuiz(quizId);
    }

    private QuizAttempt findAttempt(Long quizId, Long learnerId) {
        return attemptRepository.findByQuiz_IdAndLearner_Id(quizId, learnerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No attempt exists for this quiz."));
    }

    private User requireLearner(Long courseId, String email) {
        User user = findUser(email);
        if (!"LEARNER".equals(user.getRole())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only learners can attempt quizzes.");
        }
        requireLearnerEnrollment(user, courseId);
        return user;
    }

    private void requireLearnerEnrollment(User user, Long courseId) {
        if (!"LEARNER".equals(user.getRole())
                || !enrollmentRepository.existsByUser_IdAndCourse_Id(user.getId(), courseId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Enroll in the course to access its quizzes.");
        }
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Authenticated user was not found."));
    }

    public record QuizInput(String title, Instant dueAt, List<QuestionInput> questions) {
    }

    public record QuestionInput(String prompt, List<String> choices, Integer correctChoice) {
    }

    public record AnswerInput(Long questionId, Integer selectedChoice) {
    }

    public record QuizSummary(
            Long id,
            String title,
            Instant dueAt,
            int questionCount,
            boolean attempted,
            boolean graded,
            Integer score,
            Integer totalQuestions,
            boolean submitted,
            Instant submittedAt,
            String status) {
    }

    public record QuizView(
            Long id,
            String title,
            Instant dueAt,
            List<QuestionView> questions) {
    }

    public record AttemptView(
            Long id,
            Long quizId,
            String title,
            Instant dueAt,
            Instant startedAt,
            boolean graded,
            Integer score,
            Integer totalQuestions,
            List<QuestionView> questions,
            boolean submitted,
            Instant submittedAt,
            String status) {
    }

    public record QuestionView(
            Long id,
            String prompt,
            List<String> choices,
            Integer selectedChoice,
            Integer correctChoice,
            Boolean correct) {
    }
}
