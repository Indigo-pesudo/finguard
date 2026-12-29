package com.finguard.contacts.internal;

import com.finguard.imports.CsvColumn;
import com.finguard.imports.CsvRow;
import com.finguard.imports.RowCheck;
import com.finguard.imports.RowImporter;
import com.finguard.shared.IndianState;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class ContactImport implements RowImporter<ContactDetails> {

    private static final List<CsvColumn> COLUMNS = List.of(new CsvColumn("Name", true), new CsvColumn("Type", true),
            new CsvColumn("State", true), new CsvColumn("GSTIN", false), new CsvColumn("Address", false));
    private static final Map<String, String> COLUMN_OF_FIELD = Map.of("name", "Name", "customer", "Type",
            "stateCode", "State", "gstin", "GSTIN", "address", "Address");

    private final ContactService contacts;
    private final ContactRepository repository;
    private final Validator validator;

    ContactImport(ContactService contacts, ContactRepository repository, Validator validator) {
        this.contacts = contacts;
        this.repository = repository;
        this.validator = validator;
    }

    @Override
    public Kind kind() {
        return Kind.CONTACTS;
    }

    @Override
    public List<CsvColumn> columns() {
        return COLUMNS;
    }

    @Override
    public List<Checked<ContactDetails>> check(UUID organizationId, List<CsvRow> rows) {
        // What has the same name or GSTIN. Archived contacts count too: restoring one keeps its history.
        var known = new HashMap<String, String>();
        for (var contact : repository.findByOrganizationId(organizationId)) {
            var text = "Your contact “" + contact.getName() + "”" + (contact.isArchived() ? ", which is archived," : "");
            keys(contact.getName(), contact.getGstin()).forEach((key, what) ->
                    known.putIfAbsent(key, text + " has the same " + what + "."));
        }
        var checked = new ArrayList<Checked<ContactDetails>>();
        for (var row : rows) {
            var check = new RowCheck(row, validator);
            var type = type(row.cell("Type"), check);
            var state = state(row.cell("State"), check);
            var details = new ContactDetails(row.cell("Name"), type.equals("customer") || type.equals("both"),
                    type.equals("vendor") || type.equals("both"), state == null ? null : state.code(),
                    row.cell("GSTIN"), row.cell("Address"));
            check.validate(details, COLUMN_OF_FIELD, details::check);
            String duplicate = null;
            if (!check.hasProblems()) {
                for (var key : keys(details.name(), details.gstin()).entrySet()) {
                    var other = known.putIfAbsent(key.getKey(),
                            "Row " + row.number() + " of this file has the same " + key.getValue() + ".");
                    duplicate = duplicate == null ? other : duplicate;
                }
            }
            checked.add(check.result("Name", null, null, Stream.of(row.cell("Type"),
                    state == null ? row.cell("State") : state.displayName(), row.cell("GSTIN"))
                    .filter(text -> text != null && !text.isBlank()).toList(), duplicate, details));
        }
        return checked;
    }

    @Override
    public void save(UUID organizationId, UUID userId, ContactDetails details) {
        contacts.create(organizationId, userId, details);
    }

    private static Map<String, String> keys(String name, @Nullable String gstin) {
        return gstin == null ? Map.of("name " + CsvRow.key(name), "name")
                : Map.of("name " + CsvRow.key(name), "name", "gstin " + gstin, "GSTIN");
    }

    private static String type(@Nullable String text, RowCheck check) {
        var type = text == null ? "" : CsvRow.key(text);
        if (!List.of("customer", "vendor", "both").contains(type)) {
            check.problem("Type", "Write Customer, Vendor or Both.");
        }
        return type;
    }

    /** By name, or by GST code. Spreadsheets drop the first zero of a code. */
    private static @Nullable IndianState state(@Nullable String text, RowCheck check) {
        var name = text == null ? "" : CsvRow.key(text.replace("&", " and "));
        var found = IndianState.all().stream().filter(state -> CsvRow.key(state.displayName()).equals(name)
                || state.code().equals(name.length() == 1 ? "0" + name : name)).findFirst();
        if (found.isEmpty()) {
            check.problem("State", "Write the name of a state or its GST code, such as Maharashtra or 27.");
        }
        return found.orElse(null);
    }
}
