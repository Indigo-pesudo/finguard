import type { Expense } from '@/features/expenses/api'

export const filterLabels = { UNPAID: 'Unpaid', OVERDUE: 'Overdue', PAID: 'Paid', VOID: 'Void' }

/** Such as "Unpaid, overdue". */
export const expenseLabel = ({ status, overdue }: Expense) => filterLabels[status] + (overdue ? ', overdue' : '')
