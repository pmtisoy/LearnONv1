package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.ModuleCompletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ModuleCompletionRepository extends JpaRepository<ModuleCompletion, Long> {
    Optional<ModuleCompletion> findByUser_IdAndModule_Id(Long userId, Long moduleId);
    void deleteByUser_IdAndModule_Course_Id(Long userId, Long courseId);

    @Query("select c.module.id from ModuleCompletion c where c.user.id = :userId and c.module.course.id = :courseId")
    List<Long> findCompletedModuleIds(Long userId, Long courseId);

    @Query("select c.user.id as userId, c.module.course.id as courseId, c.module.id as moduleId, "
            + "c.completedAt as completedAt from ModuleCompletion c "
            + "where c.user.id in :userIds and c.module.course.id in :courseIds")
    List<Completion> findCompletions(List<Long> userIds, List<Long> courseIds);

    interface Completion {
        Long getUserId();
        Long getCourseId();
        Long getModuleId();
        Instant getCompletedAt();
    }
}
