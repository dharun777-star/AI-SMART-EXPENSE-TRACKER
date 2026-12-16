package com.spendsense.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public class AuthDtos {

    public record RegisterRequest(
            @NotBlank(message = "Full name is required")
            @Size(min = 2, max = 100, message = "Full name must be 2 to 100 characters")
            String fullName,

            @NotBlank(message = "Email is required")
            @Email(message = "Please enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
            String password,

            String userRole,

            @DecimalMin(value = "0.00", message = "Monthly income goal cannot be negative")
            BigDecimal monthlyIncomeGoal,

            @DecimalMin(value = "0.00", message = "Monthly budget limit cannot be negative")
            BigDecimal monthlyBudgetLimit
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Please enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            String password
    ) {}

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required")
            @Email(message = "Please enter a valid email address")
            String email
    ) {}

    public record ResetPasswordRequest(
            @NotBlank(message = "Reset token is required")
            String token,

            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
            String newPassword
    ) {}

    public record UpdateProfileRequest(
            @NotBlank(message = "Full name is required")
            @Size(min = 2, max = 100, message = "Full name must be 2 to 100 characters")
            String fullName,

            String userRole,

            @DecimalMin(value = "0.00", message = "Monthly income goal cannot be negative")
            BigDecimal monthlyIncomeGoal,

            @DecimalMin(value = "0.00", message = "Monthly budget limit cannot be negative")
            BigDecimal monthlyBudgetLimit
    ) {}

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required")
            String currentPassword,

            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 100, message = "New password must be at least 8 characters")
            String newPassword
    ) {}

    public record UserProfileResponse(
            Long id,
            String fullName,
            String email,
            String userRole,
            String currency,
            BigDecimal monthlyIncomeGoal,
            BigDecimal monthlyBudgetLimit
    ) {}

    public record AuthResponse(
            String token,
            String tokenType,
            UserProfileResponse user
    ) {}
}
