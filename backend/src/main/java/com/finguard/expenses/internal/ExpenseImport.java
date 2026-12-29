package com.finguard.expenses.internal;

import com.finguard.contacts.ContactDirectory;
import com.finguard.contacts.ContactDirectory.ContactSummary;
import com.finguard.expenses.ExpenseHistory;
import com.finguard.expenses.internal.ExpenseDetails.ExpensePaymentDetails;
import com.finguard.imports.CsvColumn;
import com.finguard.imports.CsvRow;
import com.finguard.imports.RowCheck;
import com.finguard.imports.RowImporter;
import com.finguard.shared.BusinessDates;
import com.finguard.shared.PaymentMethod;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class ExpenseImport implements RowImporter<ExpenseDetails> {

    private static final List<CsvColumn> COLUMNS = List.of(new CsvColumn("Expense date", true),
            new CsvColumn("Category", true), new CsvColumn("Description", true), new CsvColumn("Amount", true),
            new CsvColumn("Vendor", false), new CsvColumn("Due date", false), new CsvColumn("Paid on", false),
            new CsvColumn("Paid by", false), new CsvColumn("Reference", false));
    private static final Map<String, String> COLUMN_OF_FIELD = Map.of("expenseDate", "Expense date",
            "categoryId", "Category", "description", "Description", "amount", "Amount", "vendorId", "Vendor",
            "dueDate", "Due date", "payment.paidOn", "Paid on", "payment.method", "Paid by",
            "payment.reference", "Reference");

    private final ExpenseService expenses;
    private final ExpenseCategoryRepository categories;
    private final ExpenseHistory history;
    private final ContactDirectory contacts;
    private final Validator validator;
    private final Clock clock;

    ExpenseImport(ExpenseService expenses, ExpenseCategoryRepository categories, ExpenseHistory history,
            ContactDirectory contacts, Validator validator, Clock clock) {
        this.expenses = expenses;
        this.categories = categories;
        this.history = history;
        this.contacts = contacts;
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public Kind kind() {
        return Kind.EXPENSES;
    }

    @Override
    public List<CsvColumn> columns() {
        return COLUMNS;
    }

    @Override
    public List<Checked<ExpenseDetails>> check(UUID organizationId, List<CsvRow> rows) {
        var categoryByName = categories.findAll(organizationId).stream()
                .collect(Collectors.toMap(c -> CsvRow.key(c.getName()), c -> c, (first, second) -> first));
        var contactsByName = contacts.all(organizationId).stream()
                .collect(Collectors.groupingBy(c -> CsvRow.key(c.name())));
        var today = BusinessDates.today(clock);
        var read = rows.stream().map(row -> read(row, categoryByName, contactsByName, today)).toList();

        var known = known(organizationId, read);
        var checked = new ArrayList<Checked<ExpenseDetails>>();
        for (var one : read) {
            var details = one.details();
            var row = one.row();
            var duplicate = one.check().hasProblems() ? null : known.putIfAbsent(
                    key(details.expenseDate(), details.money(), details.vendorId(), details.description()),
                    "Row " + row.number() + " of this file is the same expense.");
            checked.add(one.check().result("Description",
                    one.check().hasProblems() ? null : details.money().toString(), details.expenseDate(),
                    Stream.of(row.cell("Category"), row.cell("Vendor"), details.payment() == null ? "Unpaid" : "Paid")
                            .filter(Objects::nonNull).toList(), duplicate, details));
        }
        return checked;
    }

    /** Each row is a new expense. The key of the import already prevents importing twice. */
    @Override
    public void save(UUID organizationId, UUID userId, ExpenseDetails details) {
        expenses.record(organizationId, userId, UUID.randomUUID(), details);
    }

    private record ReadRow(CsvRow row, RowCheck check, ExpenseDetails details) {
    }

    private ReadRow read(CsvRow row, Map<String, ExpenseCategory> categoryByName,
            Map<String, List<ContactSummary>> contactsByName, LocalDate today) {
        var check = new RowCheck(row, validator);
        var paidOn = check.date("Paid on");
        var method = method(row.cell("Paid by"), check);
        var reference = row.cell("Reference");
        // An unreadable date counts as well, so its problem is the only one reported.
        var payment = row.cell("Paid on") == null && method == null && reference == null ? null
                : new ExpensePaymentDetails(paidOn, method, reference);
        var details = new ExpenseDetails(category(row.cell("Category"), categoryByName, check),
                vendor(row.cell("Vendor"), contactsByName, check), row.cell("Description"), row.cell("Amount"),
                check.date("Expense date"), check.date("Due date"), payment, null);
        check.validate(details, COLUMN_OF_FIELD, () -> details.check(today));
        return new ReadRow(row, check, details);
    }

    private static @Nullable UUID category(@Nullable String name, Map<String, ExpenseCategory> byName,
            RowCheck check) {
        if (name == null) {
            return null;
        }
        var category = byName.get(CsvRow.key(name));
        if (category == null) {
            check.problem("Category", "You have no category with this name. Add it under Categories, or correct it.");
        } else if (category.isArchived()) {
            check.problem("Category", "This category is archived. Restore it, or use another.");
        }
        return category == null ? null : category.getId();
    }

    private static @Nullable UUID vendor(@Nullable String name, Map<String, List<ContactSummary>> byName,
            RowCheck check) {
        if (name == null) {
            return null;
        }
        var contacts = byName.getOrDefault(CsvRow.key(name), List.of());
        var vendors = contacts.stream().filter(c -> c.vendor() && !c.archived()).toList();
        if (vendors.size() == 1) {
            return vendors.getFirst().id();
        }
        check.problem("Vendor", vendors.size() > 1
                ? "You have more than one vendor with this name. Rename one, or leave this empty."
                : contacts.isEmpty() ? "You have no vendor with this name. Import or add it under Contacts first."
                : contacts.stream().anyMatch(ContactSummary::vendor)
                        ? "This vendor is archived. Restore it, or leave this empty."
                        : "This contact is not a vendor. Change it under Contacts first.");
        return null;
    }

    private static @Nullable PaymentMethod method(@Nullable String text, RowCheck check) {
        if (text == null) {
            return null;
        }
        var name = CsvRow.key(text).replace('-', ' ').replace('_', ' ');
        var found = Arrays.stream(PaymentMethod.values())
                .filter(m -> CsvRow.key(m.name()).replace('_', ' ').equals(name)).findFirst();
        if (found.isEmpty()) {
            check.problem("Paid by", "Write Cash, UPI, Bank transfer, Cheque, Card or Other.");
        }
        return found.orElse(null);
    }

    /** Saved expenses that are not void, by what makes two of them look the same. */
    private Map<String, String> known(UUID organizationId, List<ReadRow> read) {
        var known = new HashMap<String, String>();
        read.stream().filter(one -> !one.check().hasProblems()).map(one -> one.details().expenseDate())
                .min(LocalDate::compareTo).ifPresent(first -> history.since(organizationId, first)
                        .forEach(e -> known.put(key(e.date(), e.amount(), e.vendorId(), e.description()),
                                "You already have an expense with this date, amount, vendor and description.")));
        return known;
    }

    private static String key(LocalDate date, BigDecimal amount, @Nullable UUID vendorId, String description) {
        return date + "|" + amount.stripTrailingZeros().toPlainString() + "|" + vendorId + "|" + CsvRow.key(description);
    }
}
