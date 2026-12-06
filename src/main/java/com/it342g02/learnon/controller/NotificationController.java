package com.it342g02.learnon.controller;

import com.it342g02.learnon.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications = notifications; }
    @GetMapping public List<NotificationService.NotificationView> list(Authentication auth) {
        return notifications.list(auth.getName());
    }
    @PutMapping("/read") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(Authentication auth, @Valid @RequestBody ReadRequest input) {
        notifications.markRead(auth.getName(), input.key());
    }
    @PutMapping("/read-all") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll(Authentication auth) { notifications.markAllRead(auth.getName()); }
    public record ReadRequest(@NotBlank @Size(max = 200) String key) {}
}
