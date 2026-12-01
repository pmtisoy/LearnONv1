package com.it342g02.learnon.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Entity
@Table(
        name = "quiz_attempts",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_quiz_attempt_learner",
                columnNames = {"quiz_id", "learner_id"}))
public class QuizAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "learner_id", nullable = false)
    private User learner;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    private Instant gradedAt;

    private Instant submittedAt;

    private Integer score;

    private Integer totalQuestions;

    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuizAnswer> answers = new ArrayList<>();

    public QuizAttempt() {
    }

    @PrePersist
    protected void onCreate() {
        if (startedAt == null) {
            startedAt = Instant.now();
        }
    }

    public void replaceAnswers(List<QuizAnswer> replacement) {
        Map<Long, QuizAnswer> existing = answers.stream().collect(Collectors.toMap(
                answer -> answer.getQuestion().getId(), Function.identity()));
        var retainedQuestionIds = replacement.stream()
                .map(answer -> answer.getQuestion().getId()).collect(Collectors.toSet());
        answers.removeIf(answer -> !retainedQuestionIds.contains(answer.getQuestion().getId()));
        replacement.forEach(incoming -> {
            QuizAnswer answer = existing.get(incoming.getQuestion().getId());
            if (answer == null) {
                incoming.setAttempt(this);
                answers.add(incoming);
            } else {
                answer.setSelectedChoice(incoming.getSelectedChoice());
            }
        });
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Long getId() {
        return id;
    }

    public Quiz getQuiz() {
        return quiz;
    }

    public void setQuiz(Quiz quiz) {
        this.quiz = quiz;
    }

    public User getLearner() {
        return learner;
    }

    public void setLearner(User learner) {
        this.learner = learner;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getGradedAt() {
        return gradedAt;
    }

    public void setGradedAt(Instant gradedAt) {
        this.gradedAt = gradedAt;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public Integer getTotalQuestions() {
        return totalQuestions;
    }

    public void setTotalQuestions(Integer totalQuestions) {
        this.totalQuestions = totalQuestions;
    }

    public List<QuizAnswer> getAnswers() {
        return answers;
    }
}
