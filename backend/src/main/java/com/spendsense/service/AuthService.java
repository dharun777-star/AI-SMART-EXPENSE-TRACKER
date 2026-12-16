package com.spendsense.service;

import com.spendsense.dto.AuthDtos.*;
import com.spendsense.entity.Budget;
import com.spendsense.entity.User;
import com.spendsense.exception.BadRequestException;
import com.spendsense.exception.UnauthorizedException;
import com.spendsense.repository.BudgetRepository;
import com.spendsense.repository.UserRepository;
import com.spendsense.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final BudgetRepository budgetRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            BudgetRepository budgetRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.budgetRepository = budgetRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BadRequestException("An account with this email already exists.");
        }

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setUserRole(request.userRole() != null && !request.userRole().isBlank()
                ? request.userRole().trim().toUpperCase() : "STUDENT");
        user.setCurrency("INR");
        user.setMonthlyIncomeGoal(request.monthlyIncomeGoal() != null ? request.monthlyIncomeGoal() : BigDecimal.ZERO);
        user.setMonthlyBudgetLimit(request.monthlyBudgetLimit() != null ? request.monthlyBudgetLimit() : BigDecimal.ZERO);

        User saved = userRepository.save(user);

        // If user set an initial monthly budget limit, create the current month's OVERALL budget record
        if (saved.getMonthlyBudgetLimit().compareTo(BigDecimal.ZERO) > 0) {
            LocalDate now = LocalDate.now();
            Budget budget = new Budget();
            budget.setUser(saved);
            budget.setCategoryName("OVERALL");
            budget.setBudgetMonth(now.getMonthValue());
            budget.setBudgetYear(now.getYear());
            budget.setAmountLimit(saved.getMonthlyBudgetLimit());
            budgetRepository.save(budget);
        }

        String token = jwtService.generateToken(saved.getId(), saved.getEmail());
        return new AuthResponse(token, "Bearer", toProfile(saved));
    }

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password.");
        }

        String token = jwtService.generateToken(user.getId(), user.getEmail());
        return new AuthResponse(token, "Bearer", toProfile(user));
    }

    @Transactional
    public Map<String, Object> forgotPassword(ForgotPasswordRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        var userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isEmpty()) {
            // Return generic message without leaking user existence, no token returned
            return Map.of(
                    "message", "If that email is registered, a password reset token has been generated.",
                    "resetTokenAvailable", false
            );
        }

        User user = userOpt.get();
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        user.setResetToken(token);
        user.setResetTokenExpiry(LocalDateTime.now().plusMinutes(30));
        userRepository.save(user);

        return Map.of(
                "message", "Password reset token generated (valid for 30 minutes).",
                "resetTokenAvailable", true,
                "resetToken", token
        );
    }

    @Transactional
    public Map<String, String> resetPassword(ResetPasswordRequest request) {
        User user = userRepository.findByResetToken(request.token().trim())
                .orElseThrow(() -> new BadRequestException("Invalid or expired password reset token."));

        if (user.getResetTokenExpiry() == null || user.getResetTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Password reset token has expired. Please request a new one.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
        userRepository.save(user);

        return Map.of("message", "Password updated successfully. You can now sign in.");
    }

    public UserProfileResponse toProfile(User u) {
        return new UserProfileResponse(
                u.getId(),
                u.getFullName(),
                u.getEmail(),
                u.getUserRole(),
                u.getCurrency(),
                u.getMonthlyIncomeGoal(),
                u.getMonthlyBudgetLimit()
        );
    }
}
