package com.spendsense.repository;

import com.spendsense.entity.Budget;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Long> {
    List<Budget> findByUserIdAndBudgetMonthAndBudgetYearOrderByCategoryNameAsc(Long userId, int month, int year);
    Optional<Budget> findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(
            Long userId, String categoryName, int month, int year);
    Optional<Budget> findByIdAndUserId(Long id, Long userId);
}
