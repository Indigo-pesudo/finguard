package com.finguard.organization;

import static com.finguard.organization.Role.ACCOUNTANT;
import static com.finguard.organization.Role.OWNER;
import static com.finguard.organization.Role.VIEWER;

import java.util.Set;

/** The permission matrix from section 2 of docs/architecture.md. Each phase adds its own rows. */
public enum Permission {

    VIEW_BUSINESS(OWNER, ACCOUNTANT, VIEWER),
    EDIT_BUSINESS(OWNER),
    VIEW_MEMBERS(OWNER, ACCOUNTANT, VIEWER),
    MANAGE_MEMBERS(OWNER),
    VIEW_AUDIT_LOG(OWNER),

    VIEW_CONTACTS(OWNER, ACCOUNTANT, VIEWER),
    EDIT_CONTACTS(OWNER, ACCOUNTANT),

    /** Includes the tax rates, which explain the tax on an invoice. All invoice rows also cover credit notes. */
    VIEW_INVOICES(OWNER, ACCOUNTANT, VIEWER),
    EDIT_DRAFT_INVOICES(OWNER, ACCOUNTANT),
    ISSUE_INVOICES(OWNER, ACCOUNTANT),
    VOID_INVOICES(OWNER),
    /** All payment rows also cover tax that customers deducted (TDS). */
    VIEW_PAYMENTS(OWNER, ACCOUNTANT, VIEWER),
    RECORD_PAYMENTS(OWNER, ACCOUNTANT),
    REVERSE_PAYMENTS(OWNER),
    EDIT_TAX_RATES(OWNER),

    /** Expenses include their categories, budgets and recurring expenses. */
    VIEW_EXPENSES(OWNER, ACCOUNTANT, VIEWER),
    /** Record, change and pay. */
    EDIT_EXPENSES(OWNER, ACCOUNTANT),
    /** Reopen and void. */
    CORRECT_EXPENSES(OWNER),
    EDIT_BUDGETS(OWNER),

    /** The dashboard. */
    VIEW_REPORTS(OWNER, ACCOUNTANT, VIEWER),

    VIEW_ALERTS(OWNER, ACCOUNTANT, VIEWER),
    /** Check now and dismiss. */
    MANAGE_ALERTS(OWNER, ACCOUNTANT),
    EDIT_ALERT_LIMITS(OWNER),

    VIEW_FORECASTS(OWNER, ACCOUNTANT, VIEWER),
    VIEW_CASH_BALANCES(OWNER, ACCOUNTANT, VIEWER),
    ENTER_CASH_BALANCES(OWNER, ACCOUNTANT);

    private final Set<Role> roles;

    Permission(Role... roles) {
        this.roles = Set.of(roles);
    }

    public boolean allows(Role role) {
        return roles.contains(role);
    }
}
