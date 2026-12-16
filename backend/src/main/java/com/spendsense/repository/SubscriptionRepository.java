package com.spendsense.repository;

import com.spendsense.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    List<Subscription> findByUserIdOrderByEstimatedMonthlyCostDesc(Long userId);
    Optional<Subscription> findByIdAndUserId(Long id, Long userId);
    Optional<Subscription> findByUserIdAndNameIgnoreCase(Long userId, String name);
}
