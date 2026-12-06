package com.it342g02.learnon.repository;

import com.it342g02.learnon.entity.NotificationReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NotificationReceiptRepository extends JpaRepository<NotificationReceipt, Long> {
    List<NotificationReceipt> findByUser_Id(Long userId);
    boolean existsByUser_IdAndEventKey(Long userId, String eventKey);
}
