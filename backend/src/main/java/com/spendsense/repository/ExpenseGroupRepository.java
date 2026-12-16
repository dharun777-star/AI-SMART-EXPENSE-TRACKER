package com.spendsense.repository;

import com.spendsense.entity.ExpenseGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, Long> {
    List<ExpenseGroup> findByCreatedByIdOrderByCreatedAtDesc(Long userId);
    Optional<ExpenseGroup> findByIdAndCreatedById(Long id, Long userId);
}
