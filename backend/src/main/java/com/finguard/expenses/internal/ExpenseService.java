package com.finguard.expenses.internal;

import com.finguard.audit.AuditLog;
import com.finguard.audit.AuditLog.Change;
import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.expenses.internal.ExpenseDetails.ExpensePaymentDetails;
import com.finguard.expenses.internal.ExpenseResponse.ExpensePage;
import com.finguard.shared.ApiException;
import com.finguard.shared.BusinessDates;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each change locks the expense first and then its category, and is saved together with its audit event. */
@Service
class ExpenseService {

    static final int PAGE_SIZE = 50;
    private static final String RECORD_TYPE = "EXPENSE";

    private final ExpenseRepository expenses;
    private final ExpensePaymentRepository payments;
    private final ExpenseCategoryRepository categories;
    private final ContactDirectory contacts;
    private final AuditLog audit;
    private final Clock clock;

    ExpenseService(ExpenseRepository expenses, ExpensePaymentRepository payments,
            ExpenseCategoryRepository categories, ContactDirectory contacts, AuditLog audit, Clock clock) {
        this.expenses = expenses;
        this.payments = payments;
        this.categories = categories;
        this.contacts = contacts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ExpensePage list(UUID organizationId, @Nullable ExpenseFilter filter, int page) {
        var found = expenses.search(organizationId, filter == null ? "ALL" : filter.name(), today(),
                PageRequest.of(page, PAGE_SIZE));
        return new ExpensePage(responses(organizationId, found.getContent()), found.hasNext());
    }

    @Transactional(readOnly = true)
    public ExpenseResponse get(UUID organizationId, UUID expenseId) {
        return response(organizationId, expenses.findByOrganizationIdAndId(organizationId, expenseId)
                .orElseThrow(ExpenseService::notFound));
    }

    /** Sending the same expense again with the same key returns the first one. */
    @Transactional
    public ExpenseResponse record(UUID organizationId, UUID userId, UUID idempotencyKey, ExpenseDetails details) {
        details.check(today());
        var category = lockCategory(organizationId, details.categoryId());
        // Looked up only now: a request sent twice at once has waited here for the first one to finish.
        var earlier = expenses.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey);
        if (earlier.isPresent()) {
            if (!earlier.get().getRequestHash().equals(details.hash())) {
                throw keyAlreadyUsed();
            }
            return response(organizationId, earlier.get());
        }
        checkCategory(category);
        checkVendor(organizationId, details.vendorId());
        var expense = save(new Expense(organizationId, userId, idempotencyKey, details, category, clock.instant()));
        if (details.payment() != null) {
            pay(organizationId, userId, expense, details.payment());
        }
        var response = response(organizationId, expense);
        var values = values(response);
        if (details.payment() != null) {
            values.putAll(values(details.payment()));
        }
        audit.record(organizationId, userId, "EXPENSE_RECORDED", RECORD_TYPE, expense.getId(),
                Change.between(Map.of(), values));
        return response;
    }

    /** {@code expectedVersion} is the version the user was looking at, so no one's edit is lost unseen. */
    @Transactional
    public ExpenseResponse update(UUID organizationId, UUID userId, UUID expenseId, long expectedVersion,
            ExpenseDetails details) {
        details.check(today());
        if (details.payment() != null) {
            throw ApiException.invalidField("payment", "Save the expense first, and then mark it as paid.");
        }
        var expense = lock(organizationId, expenseId, expectedVersion, ExpenseStatus.UNPAID,
                "Only an unpaid expense can be changed. Reload the page to see its status.");
        var before = values(response(organizationId, expense));
        var category = lockCategory(organizationId, details.categoryId());
        // What the expense already has may stay, even if it has been archived since.
        if (!category.getId().equals(expense.getCategory().getId())) {
            checkCategory(category);
        }
        if (!Objects.equals(details.vendorId(), expense.getVendorId())) {
            checkVendor(organizationId, details.vendorId());
        }
        expense.apply(details, category);
        var changes = Change.between(before, values(response(organizationId, expense)));
        if (!changes.isEmpty()) {
            expense.touch(clock.instant());
            expenses.flush();
            // Always says which expense, so the event makes sense by itself.
            changes.putIfAbsent("description", new Change(expense.getDescription(), expense.getDescription()));
            audit.record(organizationId, userId, "EXPENSE_UPDATED", RECORD_TYPE, expenseId, changes);
        }
        return response(organizationId, expense);
    }

    /** Always the full amount. */
    @Transactional
    public ExpenseResponse markPaid(UUID organizationId, UUID userId, UUID expenseId, MarkPaidRequest request) {
        request.payment().check(today());
        var expense = lock(organizationId, expenseId, request.version(), ExpenseStatus.UNPAID,
                "This expense is already paid or void. Reload the page to see its status.");
        pay(organizationId, userId, expense, request.payment());
        expense.touch(clock.instant());
        expenses.flush();
        var response = response(organizationId, expense);
        var values = values(response);
        values.putAll(values(request.payment()));
        audit.record(organizationId, userId, "EXPENSE_PAID", RECORD_TYPE, expenseId, Change.between(Map.of(), values));
        return response;
    }

    /** The payment was recorded wrongly or failed. It stays in the history, and the expense is unpaid again. */
    @Transactional
    public ExpenseResponse reopen(UUID organizationId, UUID userId, UUID expenseId, CorrectionRequest request) {
        var expense = lock(organizationId, expenseId, request.version(), ExpenseStatus.PAID,
                "Only a paid expense can be reopened. Reload the page to see its status.");
        var payment = paymentsOf(organizationId, List.of(expense)).stream().filter(ExpensePayment::isActive)
                .findFirst().orElseThrow();
        payment.reverse(userId, request.reason(), clock.instant());
        expense.touch(clock.instant());
        expenses.flush();
        var response = response(organizationId, expense);
        var values = values(response);
        values.putAll(values(new ExpensePaymentDetails(payment.getPaidOn(), payment.getMethod(),
                payment.getReference())));
        values.put("reversalReason", request.reason());
        audit.record(organizationId, userId, "EXPENSE_REOPENED", RECORD_TYPE, expenseId,
                Change.between(Map.of(), values));
        return response;
    }

    /** Final. A paid expense must be reopened first, so both steps are in the history. */
    @Transactional
    public ExpenseResponse voidExpense(UUID organizationId, UUID userId, UUID expenseId, CorrectionRequest request) {
        var expense = lock(organizationId, expenseId, request.version(), ExpenseStatus.UNPAID,
                "Only an unpaid expense can be voided. If it is paid, reopen it first.");
        expense.voidExpense(userId, request.reason(), clock.instant());
        expenses.flush();
        var response = response(organizationId, expense);
        var values = values(response);
        values.put("voidReason", request.reason());
        audit.record(organizationId, userId, "EXPENSE_VOIDED", RECORD_TYPE, expenseId,
                Change.between(Map.of(), values));
        return response;
    }

    private void pay(UUID organizationId, UUID userId, Expense expense, ExpensePaymentDetails details) {
        payments.saveAndFlush(new ExpensePayment(organizationId, expense, details, userId, clock.instant()));
    }

    private Expense lock(UUID organizationId, UUID expenseId, long expectedVersion, ExpenseStatus expected,
            String wrongStatus) {
        var expense = expenses.findAndLock(organizationId, expenseId).orElseThrow(ExpenseService::notFound);
        if (ExpenseResponse.status(expense, paymentsOf(organizationId, List.of(expense))) != expected) {
            throw new ApiException(HttpStatus.CONFLICT, "EXPENSE_STATUS_CHANGED", wrongStatus);
        }
        if (expense.getVersion() != expectedVersion) {
            throw ApiException.changedBySomeoneElse();
        }
        return expense;
    }

    private ExpenseCategory lockCategory(UUID organizationId, UUID categoryId) {
        return categories.findAndLock(organizationId, categoryId)
                .orElseThrow(() -> ApiException.invalidField("categoryId", "Choose a category from the list."));
    }

    private static void checkCategory(ExpenseCategory category) {
        if (category.isArchived()) {
            throw ApiException.invalidField("categoryId", "This category is archived. Restore it, or choose another.");
        }
    }

    private void checkVendor(UUID organizationId, @Nullable UUID vendorId) {
        if (vendorId == null) {
            return;
        }
        var vendor = contacts.find(organizationId, List.of(vendorId)).stream().findFirst()
                .filter(ContactSummary::vendor)
                .orElseThrow(() -> ApiException.invalidField("vendorId", "Choose a vendor from your contacts."));
        if (vendor.archived()) {
            throw ApiException.invalidField("vendorId", "This vendor is archived. Restore it, or choose another.");
        }
    }

    /** Two different expenses with one key can meet here when they are in different categories. */
    private Expense save(Expense expense) {
        try {
            return expenses.saveAndFlush(expense);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_expenses_idempotency_key")) {
                throw keyAlreadyUsed();
            }
            throw e;
        }
    }

    private static ApiException keyAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_USED",
                "This form has already recorded an expense with other details. Check the expenses before trying again.");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This expense does not exist.");
    }

    private LocalDate today() {
        return BusinessDates.today(clock);
    }

    private List<ExpensePayment> paymentsOf(UUID organizationId, List<Expense> found) {
        return payments.findByOrganizationIdAndExpenseIdInOrderByIdDesc(organizationId,
                found.stream().map(Expense::getId).toList());
    }

    private ExpenseResponse response(UUID organizationId, Expense expense) {
        return responses(organizationId, List.of(expense)).getFirst();
    }

    private List<ExpenseResponse> responses(UUID organizationId, List<Expense> found) {
        var paid = paymentsOf(organizationId, found).stream()
                .collect(Collectors.groupingBy(ExpensePayment::getExpenseId));
        var vendorIds = found.stream().map(Expense::getVendorId).filter(Objects::nonNull).distinct().toList();
        var names = contacts.find(organizationId, vendorIds).stream()
                .collect(Collectors.toMap(ContactSummary::id, ContactSummary::name));
        return found.stream().map(e -> ExpenseResponse.from(e, e.getVendorId() == null ? null
                : names.get(e.getVendorId()), paid.getOrDefault(e.getId(), List.of()), today())).toList();
    }

    /** As recorded in the audit log. */
    private static Map<String, Object> values(ExpenseResponse expense) {
        var values = new LinkedHashMap<String, Object>();
        values.put("description", expense.description());
        values.put("category", expense.categoryName());
        values.put("vendorName", expense.vendorName());
        values.put("expenseAmount", expense.amount());
        values.put("expenseDate", expense.expenseDate().toString());
        values.put("dueDate", expense.dueDate().toString());
        return values;
    }

    private static Map<String, Object> values(ExpensePaymentDetails payment) {
        var values = new LinkedHashMap<String, Object>();
        values.put("paidOn", payment.paidOn().toString());
        values.put("method", payment.method().name());
        values.put("reference", payment.reference());
        return values;
    }
}
