package com.finguard.expenses.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.expenses.ExpensePlans;
import com.finguard.expenses.internal.ExpenseRepository.RecordedPeriod;
import com.finguard.expenses.internal.RecurringExpenseResponse.RecurringBills;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Schedules of costs that come back. ExpenseService links the bills to them. */
@Service
class RecurringExpenseService implements ExpensePlans {

    private static final String RECORD_TYPE = "RECURRING_EXPENSE";
    private static final int MONTHS_OF_BILLS = 12;

    private final RecurringExpenseRepository recurring;
    private final ExpenseRepository expenses;
    private final ExpenseService expenseService;
    private final ContactDirectory contacts;
    private final AuditLog audit;
    private final Clock clock;

    RecurringExpenseService(RecurringExpenseRepository recurring, ExpenseRepository expenses,
            ExpenseService expenseService, ContactDirectory contacts, AuditLog audit, Clock clock) {
        this.recurring = recurring;
        this.expenses = expenses;
        this.expenseService = expenseService;
        this.contacts = contacts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RecurringExpenseResponse> list(UUID organizationId) {
        return responses(organizationId, recurring.findAll(organizationId));
    }

    @Transactional(readOnly = true)
    public RecurringExpenseResponse get(UUID organizationId, UUID id) {
        return response(organizationId, find(organizationId, id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlannedExpense> withoutBill(UUID organizationId, LocalDate until) {
        var recorded = recordedMonths(organizationId, LocalDate.EPOCH);
        return recurring.findAll(organizationId).stream()
                .flatMap(r -> r.dueDates(until, recorded.getOrDefault(r.getId(), Set.of()))
                        .map(due -> new PlannedExpense(r.getId(), r.getDescription(), r.getAmount(), due)))
                .sorted(Comparator.comparing(PlannedExpense::dueOn)).toList();
    }

    @Transactional
    public RecurringExpenseResponse create(UUID organizationId, UUID userId, RecurringExpenseDetails details) {
        details.check();
        var category = expenseService.lockCategory(organizationId, details.categoryId());
        ExpenseService.checkCategory(category);
        expenseService.checkVendor(organizationId, details.vendorId());
        var saved = recurring.saveAndFlush(
                new RecurringExpense(organizationId, userId, details, category, clock.instant()));
        var response = response(organizationId, saved);
        audit.record(organizationId, userId, "RECURRING_EXPENSE_CREATED", RECORD_TYPE, saved.getId(),
                Change.between(Map.of(), values(response)));
        return response;
    }

    /** Bills that are already linked keep their month, also when the new dates would not include it. */
    @Transactional
    public RecurringExpenseResponse update(UUID organizationId, UUID userId, UUID id, long expectedVersion,
            RecurringExpenseDetails details) {
        details.check();
        var found = recurring.findAndLock(organizationId, id).orElseThrow(RecurringExpenseService::notFound);
        if (found.getVersion() != expectedVersion) {
            throw ApiException.changedBySomeoneElse();
        }
        var before = values(response(organizationId, found));
        var category = expenseService.lockCategory(organizationId, details.categoryId());
        // As for expenses, what it already has may stay after it was archived.
        if (!category.getId().equals(found.getCategory().getId())) {
            ExpenseService.checkCategory(category);
        }
        if (!Objects.equals(details.vendorId(), found.getVendorId())) {
            expenseService.checkVendor(organizationId, details.vendorId());
        }
        found.apply(details, category);
        var changes = Change.between(before, values(response(organizationId, found)));
        if (!changes.isEmpty()) {
            found.touch(clock.instant());
            recurring.flush();
            changes.putIfAbsent("recurringExpense", new Change(found.getDescription(), found.getDescription()));
            audit.record(organizationId, userId, "RECURRING_EXPENSE_UPDATED", RECORD_TYPE, id, changes);
        }
        return response(organizationId, found);
    }

    /** Suggests expenses of the same category, and of the same vendor if there is one. The user decides. */
    @Transactional(readOnly = true)
    public RecurringBills bills(UUID organizationId, UUID id) {
        var found = find(organizationId, id);
        var from = today().minusMonths(MONTHS_OF_BILLS);
        var linked = expenses.findLinked(organizationId, id, from);
        var suggested = expenses.findUnlinked(organizationId, found.getCategory().getId(), from).stream()
                .filter(e -> found.getVendorId() == null || found.getVendorId().equals(e.getVendorId())).toList();
        return new RecurringBills(expenseService.responses(organizationId, linked),
                expenseService.responses(organizationId, suggested));
    }

    private RecurringExpense find(UUID organizationId, UUID id) {
        return recurring.findByOrganizationIdAndId(organizationId, id)
                .orElseThrow(RecurringExpenseService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This recurring expense does not exist.");
    }

    private LocalDate today() {
        return BusinessDates.today(clock);
    }

    private RecurringExpenseResponse response(UUID organizationId, RecurringExpense found) {
        return responses(organizationId, List.of(found)).getFirst();
    }

    private List<RecurringExpenseResponse> responses(UUID organizationId, List<RecurringExpense> found) {
        var today = today();
        var recorded = recordedMonths(organizationId, today.withDayOfMonth(1));
        var vendorIds = found.stream().map(RecurringExpense::getVendorId).filter(Objects::nonNull).distinct().toList();
        var names = contacts.find(organizationId, vendorIds).stream()
                .collect(Collectors.toMap(ContactSummary::id, ContactSummary::name));
        return found.stream().map(r -> new RecurringExpenseResponse(r.getId(), r.getCategory().getId(),
                r.getCategory().getName(), r.getVendorId(),
                r.getVendorId() == null ? null : names.get(r.getVendorId()), r.getDescription(),
                r.getAmount().toString(), r.getFrequency(), r.getFirstDueOn(), r.getEndsOn(),
                r.nextDueOn(today, recorded.getOrDefault(r.getId(), Set.of())), r.getVersion())).toList();
    }

    /** The months from {@code from} that already have a bill, by recurring expense. */
    private Map<UUID, Set<YearMonth>> recordedMonths(UUID organizationId, LocalDate from) {
        return expenses.findRecordedPeriods(organizationId, from).stream()
                .collect(Collectors.groupingBy(RecordedPeriod::recurringExpenseId,
                        Collectors.mapping(p -> YearMonth.from(p.period()), Collectors.toSet())));
    }

    /** As recorded in the audit log. */
    private static Map<String, Object> values(RecurringExpenseResponse saved) {
        var values = new LinkedHashMap<String, Object>();
        values.put("recurringExpense", saved.description());
        values.put("category", saved.categoryName());
        values.put("vendorName", saved.vendorName());
        values.put("expenseAmount", saved.amount());
        values.put("frequency", saved.frequency().name());
        values.put("firstDueOn", saved.firstDueOn().toString());
        values.put("endsOn", saved.endsOn() == null ? null : saved.endsOn().toString());
        return values;
    }
}
