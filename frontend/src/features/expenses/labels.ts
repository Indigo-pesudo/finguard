import type { Expense } from '@/features/expenses/api'

export const filterLabels = { UNPAID: 'Unpaid', OVERDUE: 'Overdue', PAID: 'Paid', VOID: 'Void' }

export const frequencyLabels = { MONTHLY: 'Every month', QUARTERLY: 'Every 3 months', YEARLY: 'Every year' }

/** Such as "Unpaid, overdue". */
export const expenseLabel = ({ status, overdue }: Expense) => filterLabels[status] + (overdue ? ', overdue' : '')
