package com.finguard.expenses.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Every method needs the business ID, as in ContactRepository. */
interface ExpensePaymentRepository extends Repository<ExpensePayment, UUID> {

    ExpensePayment saveAndFlush(ExpensePayment payment);

    /** Newest first. */
    List<ExpensePayment> findByOrganizationIdAndExpenseIdInOrderByIdDesc(UUID organizationId,
            Collection<UUID> expenseIds);
}
