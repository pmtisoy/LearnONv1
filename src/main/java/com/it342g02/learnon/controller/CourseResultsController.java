package com.it342g02.learnon.controller;

import com.it342g02.learnon.service.CourseResultsService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CourseResultsController {
    private final CourseResultsService resultsService;

    public CourseResultsController(CourseResultsService resultsService) {
        this.resultsService = resultsService;
    }

    @GetMapping("/api/courses/{courseId}/results")
    public CourseResultsService.CourseResultsView getByCourse(
            @PathVariable Long courseId, Authentication authentication) {
        return resultsService.getByCourse(courseId, authentication.getName());
    }
}
