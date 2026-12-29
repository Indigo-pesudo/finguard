package com.finguard.expenses.internal;

import com.finguard.identity.CurrentUser;
import com.finguard.imports.CsvImports;
import com.finguard.imports.ImportCheck;
import com.finguard.imports.ImportResult;
import com.finguard.organization.Permission;
import com.finguard.organization.RequiresPermission;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/expenses/import")
class ExpenseImportController {

    private final CsvImports imports;
    private final ExpenseImport expenses;

    ExpenseImportController(CsvImports imports, ExpenseImport expenses) {
        this.imports = imports;
        this.expenses = expenses;
    }

    @GetMapping(path = "/template", produces = "text/csv")
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ResponseEntity<String> template(@PathVariable UUID organizationId) {
        return imports.template(expenses);
    }

    /** Saves nothing. */
    @PostMapping(path = "/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ImportCheck check(@PathVariable UUID organizationId, @RequestPart MultipartFile file) {
        return imports.check(organizationId, file, expenses);
    }

    /** {@code include} has the rows of possible duplicates to import, and {@code rows} is how many are expected. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresPermission(Permission.EDIT_EXPENSES)
    ImportResult run(@PathVariable UUID organizationId, @AuthenticationPrincipal CurrentUser user,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @RequestPart MultipartFile file,
            @RequestParam(defaultValue = "") List<Integer> include, @RequestParam int rows) {
        return imports.run(organizationId, user.id(), idempotencyKey, file, include, rows, expenses);
    }
}
