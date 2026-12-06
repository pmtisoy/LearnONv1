package com.it342g02.learnon.controller;

import com.it342g02.learnon.service.QuizAnalyticsService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class QuizAnalyticsController {
    private final QuizAnalyticsService analytics;
    public QuizAnalyticsController(QuizAnalyticsService analytics) { this.analytics = analytics; }
    @GetMapping("/api/quizzes/{quizId}/analytics")
    public QuizAnalyticsService.AnalyticsView get(@PathVariable Long quizId, Authentication auth) {
        return analytics.get(quizId, auth.getName());
    }
}
