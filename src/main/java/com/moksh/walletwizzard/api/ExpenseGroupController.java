package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.GroupBalanceDto;
import com.moksh.walletwizzard.dto.GroupExpenseDto;
import com.moksh.walletwizzard.dto.GroupSettlementDto;
import com.moksh.walletwizzard.dto.GroupSummaryDto;
import com.moksh.walletwizzard.service.ExpenseGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class ExpenseGroupController {

    private final ExpenseGroupService groupService;

    @PostMapping
    public ResponseEntity<GroupSummaryDto> create(
            @RequestParam String name,
            @RequestParam(required = false) String notes,
            @RequestBody(required = false) List<UUID> memberIds) {
        var group = groupService.createGroup(name, notes, memberIds != null ? memberIds : List.of());
        return ResponseEntity.status(HttpStatus.CREATED).body(
                new GroupSummaryDto(group.getId(), group.getName(), 0, BigDecimal.ZERO, group.getNotes()));
    }

    @GetMapping
    public List<GroupSummaryDto> list() {
        return groupService.listGroups();
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<Void> addMember(@PathVariable UUID id, @RequestParam UUID personId) {
        groupService.addMember(id, personId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/expenses")
    public ResponseEntity<GroupExpenseDto> addExpense(
            @PathVariable UUID id,
            @RequestParam String description,
            @RequestParam BigDecimal amount,
            @RequestParam(required = false) UUID paidByPersonId,
            @RequestParam(required = false) UUID expenseAccountId,
            @RequestParam(required = false) UUID bankAccountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                groupService.addExpense(id, description, amount, paidByPersonId, expenseAccountId, bankAccountId, date));
    }

    @GetMapping("/{id}/expenses")
    public List<GroupExpenseDto> listExpenses(@PathVariable UUID id) {
        return groupService.listGroupExpenses(id);
    }

    @GetMapping("/{id}/balance")
    public GroupBalanceDto balance(@PathVariable UUID id) {
        return groupService.getGroupBalance(id);
    }

    @GetMapping("/{id}/settlement")
    public GroupSettlementDto settlement(@PathVariable UUID id) {
        return groupService.getSimplifiedSettlement(id);
    }

    @PostMapping("/{id}/settle/{personId}")
    public GroupBalanceDto settle(
            @PathVariable UUID id,
            @PathVariable UUID personId,
            @RequestParam UUID bankAccountId,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return groupService.settleGroupMember(id, personId, bankAccountId, amount, date);
    }

    @DeleteMapping("/{id}/expenses/{expenseId}")
    public ResponseEntity<Void> deleteExpense(@PathVariable UUID id, @PathVariable UUID expenseId) {
        groupService.deleteGroupExpense(expenseId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        groupService.deleteGroup(id);
        return ResponseEntity.noContent().build();
    }
}
