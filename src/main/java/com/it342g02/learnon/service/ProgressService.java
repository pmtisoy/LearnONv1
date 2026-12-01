package com.it342g02.learnon.service;

import com.it342g02.learnon.entity.Course;
import com.it342g02.learnon.entity.Enrollment;
import com.it342g02.learnon.entity.Progress;
import com.it342g02.learnon.entity.User;
import com.it342g02.learnon.repository.CourseModuleRepository;
import com.it342g02.learnon.repository.ModuleCompletionRepository;
import com.it342g02.learnon.repository.EnrollmentRepository;
import com.it342g02.learnon.repository.ProgressRepository;
import com.it342g02.learnon.repository.QuizAttemptRepository;
import com.it342g02.learnon.repository.QuizRepository;
import com.it342g02.learnon.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.time.ZoneOffset;
import java.util.stream.Collectors;

@Service
@Transactional
public class ProgressService {

    private final ProgressRepository progressRepository;
    private final UserRepository userRepository;
    private final CourseModuleRepository moduleRepository;
    private final ModuleCompletionRepository completionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseService courseService;
    private final QuizRepository quizRepository;
    private final QuizAttemptRepository quizAttemptRepository;

    public ProgressService(
            ProgressRepository progressRepository,
            UserRepository userRepository,
            CourseModuleRepository moduleRepository,
            ModuleCompletionRepository completionRepository,
            EnrollmentRepository enrollmentRepository,
            CourseService courseService,
            QuizRepository quizRepository,
            QuizAttemptRepository quizAttemptRepository) {
        this.progressRepository = progressRepository;
        this.userRepository = userRepository;
        this.moduleRepository = moduleRepository;
        this.completionRepository = completionRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.courseService = courseService;
        this.quizRepository = quizRepository;
        this.quizAttemptRepository = quizAttemptRepository;
    }

    public ProgressView updateProgress(
            Long userId,
            Long courseId,
            int completedLessons,
            int totalLessons,
            String authenticatedEmail) {

        User authenticatedUser = findUser(authenticatedEmail);
        if (!"LEARNER".equals(authenticatedUser.getRole())
                || !authenticatedUser.getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Learners can only update their own progress.");
        }
        throw new ResponseStatusException(HttpStatus.GONE,
                "Progress is now automatic. Mark individual lessons complete instead.");
    }

    @Transactional(readOnly = true)
    public ProgressView getByUserAndCourse(Long userId, Long courseId, String authenticatedEmail) {
        User authenticatedUser = findUser(authenticatedEmail);
        if ("TEACHER".equals(authenticatedUser.getRole())) {
            courseService.requireTeacherOwnedCourse(courseId, authenticatedEmail);
        } else if (!"LEARNER".equals(authenticatedUser.getRole())
                || !authenticatedUser.getId().equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "You cannot view this progress record.");
        }
        Enrollment enrollment = enrollmentRepository.findByUser_IdAndCourse_Id(userId, courseId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Progress record not found."));
        return toViews(List.of(enrollment),
                progressRepository.findByUser_IdAndCourse_Id(userId, courseId).stream().toList())
                .get(0);
    }

    @Transactional(readOnly = true)
    public List<ProgressView> getByUser(Long userId, String authenticatedEmail) {
        User authenticatedUser = findUser(authenticatedEmail);
        if (!"LEARNER".equals(authenticatedUser.getRole())
                || !authenticatedUser.getId().equals(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Learners can only view their own progress.");
        }

        return toViews(enrollmentRepository.findByUser_IdOrderByEnrolledAtDesc(userId),
                progressRepository.findByUser_Id(userId));
    }

    @Transactional(readOnly = true)
    public List<ProgressView> getByCourse(Long courseId, String authenticatedEmail) {
        courseService.requireTeacherOwnedCourse(courseId, authenticatedEmail);
        return toViews(enrollmentRepository.findByCourse_Id(courseId),
                progressRepository.findByCourse_Id(courseId));
    }

    private List<ProgressView> toViews(List<Enrollment> enrollments, List<Progress> lessonProgress) {
        if (enrollments.isEmpty()) {
            return List.of();
        }

        List<Long> courseIds = enrollments.stream().map(e -> e.getCourse().getId()).distinct().toList();
        List<Long> learnerIds = enrollments.stream().map(e -> e.getUser().getId()).distinct().toList();
        Map<Long, Long> totals = new HashMap<>();
        quizRepository.countByCourses(courseIds)
                .forEach(count -> totals.put(count.getCourseId(), count.getTotal()));
        Map<LearnerCourse, Long> completed = new HashMap<>();
        quizAttemptRepository.countCompletedQuizzes(courseIds, learnerIds, Instant.now())
                .forEach(count -> completed.put(
                        new LearnerCourse(count.getLearnerId(), count.getCourseId()), count.getTotal()));
        Map<Long, List<CourseModuleRepository.Outline>> outlines = moduleRepository.findOutlines(courseIds)
                .stream().collect(Collectors.groupingBy(CourseModuleRepository.Outline::getCourseId));
        Map<LearnerCourse, Set<Long>> completedModules = new HashMap<>();
        Map<LearnerCourse, Instant> lastCompleted = new HashMap<>();
        completionRepository.findCompletions(learnerIds, courseIds).forEach(completion -> {
            LearnerCourse key = new LearnerCourse(completion.getUserId(), completion.getCourseId());
            completedModules.computeIfAbsent(key, ignored -> new HashSet<>()).add(completion.getModuleId());
            lastCompleted.merge(key, completion.getCompletedAt(), (a, b) -> a.isAfter(b) ? a : b);
        });
        Map<LearnerCourse, Progress> legacy = new HashMap<>();
        lessonProgress.forEach(p -> legacy.put(new LearnerCourse(p.getUser().getId(), p.getCourse().getId()), p));

        return enrollments.stream().map(enrollment -> {
            Long courseId = enrollment.getCourse().getId();
            LearnerCourse key = new LearnerCourse(enrollment.getUser().getId(), courseId);
            List<CourseModuleRepository.Outline> modules = outlines.getOrDefault(courseId, List.of());
            Set<Long> done = completedModules.getOrDefault(key, Set.of());
            int completedLessons = done.size();
            int totalLessons = modules.size();
            var next = modules.stream().filter(m -> !done.contains(m.getId())).findFirst().orElse(null);
            long totalQuizzes = totals.getOrDefault(courseId, 0L);
            long completedQuizzes = completed.getOrDefault(key, 0L);
            long total = totalLessons + totalQuizzes;
            double percentage = total == 0 ? 0.0 : (completedLessons + completedQuizzes) * 100.0 / total;
            Progress old = legacy.get(key);
            Instant latest = lastCompleted.get(key);
            return new ProgressView(old == null ? null : old.getId(),
                    enrollment.getUser(), enrollment.getCourse(), completedLessons, totalLessons,
                    completedQuizzes, totalQuizzes, percentage,
                    latest == null ? null : LocalDateTime.ofInstant(latest, ZoneOffset.UTC),
                    next == null ? null : next.getId(), next == null ? null : next.getTitle());
        }).toList();
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Authenticated user was not found."));
    }

    private record LearnerCourse(Long learnerId, Long courseId) {}

    public record ProgressView(
            Long id,
            User user,
            Course course,
            int completedLessons,
            int totalLessons,
            long completedQuizzes,
            long totalQuizzes,
            double completionPercentage,
            LocalDateTime updatedAt,
            Long nextModuleId,
            String nextModuleTitle) {}
}
