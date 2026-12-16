package com.spendsense.service;

import com.spendsense.dto.AuthDtos.*;
import com.spendsense.entity.Budget;
import com.spendsense.entity.User;
import com.spendsense.exception.BadRequestException;
import com.spendsense.repository.BudgetRepository;
import com.spendsense.repository.UserRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final BudgetRepository budgetRepository;
    private final CurrentUserHelper currentUserHelper;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;

    public UserService(
            UserRepository userRepository,
            BudgetRepository budgetRepository,
            CurrentUserHelper currentUserHelper,
            AuthService authService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.budgetRepository = budgetRepository;
        this.currentUserHelper = currentUserHelper;
        this.authService = authService;
        this.passwordEncoder = passwordEncoder;
    }

    public UserProfileResponse getProfile() {
        return authService.toProfile(currentUserHelper.getAuthenticatedUser());
    }

    @Transactional
    public UserProfileResponse updateProfile(UpdateProfileRequest request) {
        User user = currentUserHelper.getAuthenticatedUser();
        user.setFullName(request.fullName().trim());
        if (request.userRole() != null && !request.userRole().isBlank()) {
            user.setUserRole(request.userRole().trim().toUpperCase());
        }
        if (request.monthlyIncomeGoal() != null) {
            user.setMonthlyIncomeGoal(request.monthlyIncomeGoal());
        }
        if (request.monthlyBudgetLimit() != null) {
            user.setMonthlyBudgetLimit(request.monthlyBudgetLimit());
            LocalDate now = LocalDate.now();
            if (request.monthlyBudgetLimit().compareTo(BigDecimal.ZERO) > 0) {
                Budget overall = budgetRepository
                        .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(
                                user.getId(), "OVERALL", now.getMonthValue(), now.getYear())
                        .orElseGet(() -> {
                            Budget b = new Budget();
                            b.setUser(user);
                            b.setCategoryName("OVERALL");
                            b.setBudgetMonth(now.getMonthValue());
                            b.setBudgetYear(now.getYear());
                            return b;
                        });
                overall.setAmountLimit(request.monthlyBudgetLimit());
                budgetRepository.save(overall);
            }
        }
        User saved = userRepository.save(user);
        return authService.toProfile(saved);
    }

    @Transactional
    public Map<String, String> changePassword(ChangePasswordRequest request) {
        User user = currentUserHelper.getAuthenticatedUser();
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        return Map.of("message", "Password changed successfully.");
    }
}
