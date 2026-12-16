package com.spendsense.service;

import com.spendsense.dto.GroupDtos.*;
import com.spendsense.entity.ExpenseGroup;
import com.spendsense.entity.GroupExpense;
import com.spendsense.entity.GroupMember;
import com.spendsense.entity.User;
import com.spendsense.exception.BadRequestException;
import com.spendsense.exception.ResourceNotFoundException;
import com.spendsense.repository.ExpenseGroupRepository;
import com.spendsense.repository.GroupExpenseRepository;
import com.spendsense.repository.GroupMemberRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class GroupService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupExpenseRepository expenseRepository;
    private final CurrentUserHelper currentUserHelper;

    public GroupService(
            ExpenseGroupRepository groupRepository,
            GroupMemberRepository memberRepository,
            GroupExpenseRepository expenseRepository,
            CurrentUserHelper currentUserHelper) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.expenseRepository = expenseRepository;
        this.currentUserHelper = currentUserHelper;
    }

    public List<GroupSummaryDto> listGroups() {
        User user = currentUserHelper.getAuthenticatedUser();
        return groupRepository.findByCreatedByIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(g -> new GroupSummaryDto(
                        g.getId(),
                        g.getName(),
                        g.getDescription(),
                        memberRepository.findByGroupIdOrderByIdAsc(g.getId()).size(),
                        expenseRepository.findByGroupIdOrderByExpenseDateDescIdDesc(g.getId()).size()
                ))
                .toList();
    }

    @Transactional
    public GroupDetailResponse createGroup(CreateGroupRequest req) {
        User user = currentUserHelper.getAuthenticatedUser();
        ExpenseGroup group = new ExpenseGroup();
        group.setCreatedBy(user);
        group.setName(req.name().trim());
        group.setDescription(req.description() != null ? req.description().trim() : null);
        ExpenseGroup saved = groupRepository.save(group);

        // Automatically add creator as first member
        GroupMember owner = new GroupMember();
        owner.setGroup(saved);
        owner.setMemberName(user.getFullName());
        owner.setMemberEmail(user.getEmail());
        owner.setLinkedUser(user);
        memberRepository.save(owner);

        if (req.initialMembers() != null) {
            for (String mName : req.initialMembers()) {
                if (mName != null && !mName.isBlank() && !mName.trim().equalsIgnoreCase(user.getFullName())) {
                    GroupMember gm = new GroupMember();
                    gm.setGroup(saved);
                    gm.setMemberName(mName.trim());
                    memberRepository.save(gm);
                }
            }
        }

        return getGroupDetail(saved.getId());
    }

    @Transactional
    public GroupDetailResponse addMember(Long groupId, AddMemberRequest req) {
        ExpenseGroup group = getOwnedGroup(groupId);
        GroupMember member = new GroupMember();
        member.setGroup(group);
        member.setMemberName(req.memberName().trim());
        member.setMemberEmail(req.memberEmail() != null && !req.memberEmail().isBlank() ? req.memberEmail().trim() : null);
        memberRepository.save(member);
        return getGroupDetail(groupId);
    }

    @Transactional
    public GroupDetailResponse addExpense(Long groupId, CreateGroupExpenseRequest req) {
        ExpenseGroup group = getOwnedGroup(groupId);
        GroupMember payer = memberRepository.findByIdAndGroupId(req.paidByMemberId(), groupId)
                .orElseThrow(() -> new BadRequestException("Payer does not belong to this group."));

        List<Long> uniqueParticipantIds = req.participantMemberIds().stream().distinct().toList();
        if (uniqueParticipantIds.isEmpty()) {
            throw new BadRequestException("Select at least one participant.");
        }
        for (Long pid : uniqueParticipantIds) {
            memberRepository.findByIdAndGroupId(pid, groupId)
                    .orElseThrow(() -> new BadRequestException("One or more selected participants do not belong to this group."));
        }

        GroupExpense expense = new GroupExpense();
        expense.setGroup(group);
        expense.setPaidByMember(payer);
        expense.setTitle(req.title().trim());
        expense.setAmount(req.amount().setScale(2, RoundingMode.HALF_UP));
        expense.setExpenseDate(req.expenseDate());
        expense.setParticipantMemberIds(uniqueParticipantIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        expense.setSettlement(req.settlement());
        expenseRepository.save(expense);

        return getGroupDetail(groupId);
    }

    public GroupDetailResponse getGroupDetail(Long groupId) {
        ExpenseGroup group = getOwnedGroup(groupId);
        List<GroupMember> members = memberRepository.findByGroupIdOrderByIdAsc(groupId);
        Map<Long, GroupMember> memberMap = members.stream()
                .collect(Collectors.toMap(GroupMember::getId, m -> m, (a, b) -> a, LinkedHashMap::new));

        List<GroupExpense> expenses = expenseRepository.findByGroupIdOrderByExpenseDateDescIdDesc(groupId);

        // Exact integer paise tracking to prevent rounding drift or duplicate settlements
        Map<Long, Long> netPaise = new LinkedHashMap<>();
        for (GroupMember m : members) {
            netPaise.put(m.getId(), 0L);
        }

        List<GroupExpenseDto> expenseDtos = new ArrayList<>();
        for (GroupExpense exp : expenses) {
            List<Long> pIds = parseIds(exp.getParticipantMemberIds()).stream()
                    .filter(memberMap::containsKey)
                    .toList();
            if (pIds.isEmpty()) continue;

            long totalPaise = exp.getAmount().movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValue();
            long payerId = exp.getPaidByMember().getId();
            netPaise.merge(payerId, totalPaise, Long::sum);

            int n = pIds.size();
            long baseShare = totalPaise / n;
            long remainder = totalPaise % n;
            for (int i = 0; i < n; i++) {
                long share = baseShare + (i < remainder ? 1 : 0);
                netPaise.merge(pIds.get(i), -share, Long::sum);
            }

            BigDecimal perPerson = exp.getAmount().divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
            List<String> pNames = pIds.stream().map(id -> memberMap.get(id).getMemberName()).toList();
            expenseDtos.add(new GroupExpenseDto(
                    exp.getId(),
                    exp.getTitle(),
                    exp.getAmount(),
                    exp.getExpenseDate(),
                    payerId,
                    exp.getPaidByMember().getMemberName(),
                    pIds,
                    pNames,
                    perPerson,
                    exp.isSettlement()
            ));
        }

        List<MemberBalanceDto> balances = members.stream()
                .map(m -> new MemberBalanceDto(
                        m.getId(),
                        m.getMemberName(),
                        BigDecimal.valueOf(netPaise.getOrDefault(m.getId(), 0L), 2)
                ))
                .toList();

        List<SettlementTransferDto> settlements = computeMinimalSettlements(members, netPaise);

        List<GroupMemberDto> memberDtos = members.stream()
                .map(m -> new GroupMemberDto(m.getId(), m.getMemberName(), m.getMemberEmail()))
                .toList();

        return new GroupDetailResponse(
                group.getId(), group.getName(), group.getDescription(),
                memberDtos, expenseDtos, balances, settlements
        );
    }

    private List<SettlementTransferDto> computeMinimalSettlements(List<GroupMember> members, Map<Long, Long> netPaise) {
        record Node(Long id, String name, long amount) {}

        PriorityQueue<Node> debtors = new PriorityQueue<>(Comparator.comparingLong(Node::amount).reversed());
        PriorityQueue<Node> creditors = new PriorityQueue<>(Comparator.comparingLong(Node::amount).reversed());

        for (GroupMember m : members) {
            long net = netPaise.getOrDefault(m.getId(), 0L);
            if (net < 0) debtors.add(new Node(m.getId(), m.getMemberName(), -net));
            else if (net > 0) creditors.add(new Node(m.getId(), m.getMemberName(), net));
        }

        List<SettlementTransferDto> transfers = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            Node d = debtors.poll();
            Node c = creditors.poll();
            long transfer = Math.min(d.amount(), c.amount());

            if (transfer > 0) {
                transfers.add(new SettlementTransferDto(
                        d.id(), d.name(), c.id(), c.name(), BigDecimal.valueOf(transfer, 2)
                ));
            }
            if (d.amount() > transfer) {
                debtors.add(new Node(d.id(), d.name(), d.amount() - transfer));
            }
            if (c.amount() > transfer) {
                creditors.add(new Node(c.id(), c.name(), c.amount() - transfer));
            }
        }
        return transfers;
    }

    private ExpenseGroup getOwnedGroup(Long groupId) {
        User user = currentUserHelper.getAuthenticatedUser();
        return groupRepository.findByIdAndCreatedById(groupId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Group not found."));
    }

    private List<Long> parseIds(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .toList();
    }
}
