package com.spendsense.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class GroupDtos {

    public record CreateGroupRequest(
            @NotBlank(message = "Group name is required")
            @Size(max = 120)
            String name,

            @Size(max = 255)
            String description,

            List<String> initialMembers
    ) {}

    public record AddMemberRequest(
            @NotBlank(message = "Member name is required")
            @Size(max = 100)
            String memberName,

            @Email(message = "Invalid member email")
            String memberEmail
    ) {}

    public record CreateGroupExpenseRequest(
            @NotBlank(message = "Expense title is required")
            @Size(max = 150)
            String title,

            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
            BigDecimal amount,

            @NotNull(message = "Expense date is required")
            LocalDate expenseDate,

            @NotNull(message = "Payer is required")
            Long paidByMemberId,

            @NotEmpty(message = "Select at least one participant")
            List<Long> participantMemberIds,

            boolean settlement
    ) {}

    public record GroupMemberDto(
            Long id,
            String memberName,
            String memberEmail
    ) {}

    public record GroupExpenseDto(
            Long id,
            String title,
            BigDecimal amount,
            LocalDate expenseDate,
            Long paidByMemberId,
            String paidByName,
            List<Long> participantMemberIds,
            List<String> participantNames,
            BigDecimal perPersonShare,
            boolean settlement
    ) {}

    public record MemberBalanceDto(
            Long memberId,
            String memberName,
            BigDecimal netBalance
    ) {}

    public record SettlementTransferDto(
            Long fromMemberId,
            String fromMemberName,
            Long toMemberId,
            String toMemberName,
            BigDecimal amount
    ) {}

    public record GroupSummaryDto(
            Long id,
            String name,
            String description,
            int memberCount,
            int expenseCount
    ) {}

    public record GroupDetailResponse(
            Long id,
            String name,
            String description,
            List<GroupMemberDto> members,
            List<GroupExpenseDto> expenses,
            List<MemberBalanceDto> balances,
            List<SettlementTransferDto> settlements
    ) {}
}
