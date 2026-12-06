package com.it342g02.learnon.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "quiz_questions")
public class QuizQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_id", nullable = false)
    private Quiz quiz;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String prompt;

    @Column(nullable = false, length = 500)
    private String choice1;

    @Column(nullable = false, length = 500)
    private String choice2;

    @Column(length = 500)
    private String choice3;

    @Column(length = 500)
    private String choice4;

    @Column(length = 500)
    private String choice5;

    @Column(length = 500)
    private String choice6;

    public String getChoice5() { return choice5; }
    public void setChoice5(String value) { choice5 = value; }
    public String getChoice6() { return choice6; }
    public void setChoice6(String value) { choice6 = value; }

    public java.util.List<String> getChoices() {
        return java.util.stream.Stream.of(choice1, choice2, choice3, choice4, choice5, choice6)
                .filter(java.util.Objects::nonNull).toList();
    }

    @Column(nullable = false)
    private int correctChoice;

    public QuizQuestion() {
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

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public String getChoice1() {
        return choice1;
    }

    public void setChoice1(String choice1) {
        this.choice1 = choice1;
    }

    public String getChoice2() {
        return choice2;
    }

    public void setChoice2(String choice2) {
        this.choice2 = choice2;
    }

    public String getChoice3() {
        return choice3;
    }

    public void setChoice3(String choice3) {
        this.choice3 = choice3;
    }

    public String getChoice4() {
        return choice4;
    }

    public void setChoice4(String choice4) {
        this.choice4 = choice4;
    }

    public int getCorrectChoice() {
        return correctChoice;
    }

    public void setCorrectChoice(int correctChoice) {
        this.correctChoice = correctChoice;
    }
}
