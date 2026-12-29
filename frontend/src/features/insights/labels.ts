import type { Alert, AlertLimits, AlertStatus } from '@/features/insights/api'

export const ruleLabels: Record<Alert['rule'], string> = {
  LARGE_EXPENSE: 'Large expense',
  SPENDING_INCREASE: 'Spending increase',
  OVERDUE_INVOICE: 'Overdue invoice',
  REPEATED_DELAY: 'Often pays late',
  POSSIBLE_DUPLICATE: 'Possible duplicate',
  BUDGET_NEAR: 'Close to a budget',
  BUDGET_OVER: 'Over a budget',
}

export const alertStatusLabels: Record<AlertStatus, string> = {
  OPEN: 'Open',
  DISMISSED: 'Dismissed',
  RESOLVED: 'Resolved',
}

/** The form shows the limits in these groups and in this order. */
export const limitGroups: { title: string; note: string; fields: [keyof AlertLimits, string][] }[] = [
  {
    title: ruleLabels.LARGE_EXPENSE,
    note: 'Compares an expense with the usual (median) one in its category.',
    fields: [
      ['largeMultiple', 'Times the usual amount'],
      ['largeMinHistory', 'Earlier expenses needed'],
    ],
  },
  {
    title: ruleLabels.SPENDING_INCREASE,
    note: 'Compares a complete month with the 3 to 6 months before it, for each category.',
    fields: [
      ['increasePercentage', 'Percent above the usual month'],
      ['increaseMinAmount', 'Smallest increase in ₹'],
    ],
  },
  {
    title: ruleLabels.REPEATED_DELAY,
    note: 'Looks at the last invoices that a customer paid in full.',
    fields: [
      ['delayInvoices', 'Paid invoices to look at'],
      ['delayMinLate', 'How many must be late'],
      ['delayDays', 'Days late that are still fine'],
    ],
  },
  {
    title: ruleLabels.POSSIBLE_DUPLICATE,
    note: 'Compares expenses with the same vendor and amount.',
    fields: [['duplicateDays', 'Most days between them']],
  },
]
