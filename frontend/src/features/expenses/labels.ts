import type { Expense } from '@/features/expenses/api'
import { formatMoney } from '@/lib/money'

export const filterLabels = { UNPAID: 'Unpaid', OVERDUE: 'Overdue', PAID: 'Paid', VOID: 'Void' }

export const frequencyLabels = { MONTHLY: 'Every month', QUARTERLY: 'Every 3 months', YEARLY: 'Every year' }

/** Such as "Unpaid, overdue". */
export const expenseLabel = ({ status, overdue }: Expense) => filterLabels[status] + (overdue ? ', overdue' : '')

/** What is left of a limit. The backend sends a negative amount when more was spent. */
export const leftText = (left: string) =>
  left.startsWith('-') ? `${formatMoney(left.slice(1))} over` : `${formatMoney(left)} left`
