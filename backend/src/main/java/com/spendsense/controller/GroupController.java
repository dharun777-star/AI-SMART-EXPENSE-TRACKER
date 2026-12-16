package com.spendsense.controller;

import com.spendsense.dto.GroupDtos.*;
import com.spendsense.service.GroupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping
    public ResponseEntity<List<GroupSummaryDto>> listGroups() {
        return ResponseEntity.ok(groupService.listGroups());
    }

    @PostMapping
    public ResponseEntity<GroupDetailResponse> createGroup(@Valid @RequestBody CreateGroupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.createGroup(request));
    }

    @GetMapping("/{groupId}")
    public ResponseEntity<GroupDetailResponse> getGroupDetail(@PathVariable Long groupId) {
        return ResponseEntity.ok(groupService.getGroupDetail(groupId));
    }

    @PostMapping("/{groupId}/members")
    public ResponseEntity<GroupDetailResponse> addMember(
            @PathVariable Long groupId,
            @Valid @RequestBody AddMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.addMember(groupId, request));
    }

    @PostMapping("/{groupId}/expenses")
    public ResponseEntity<GroupDetailResponse> addExpense(
            @PathVariable Long groupId,
            @Valid @RequestBody CreateGroupExpenseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(groupService.addExpense(groupId, request));
    }
}
