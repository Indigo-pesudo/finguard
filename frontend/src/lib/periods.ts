/** Dates such as "2026-12-01". Both days are included. */
export type Period = { from: string; to: string }

export const periodLabels = {
  THIS_MONTH: 'This month',
  LAST_MONTH: 'Last month',
  THIS_YEAR: 'This financial year',
  LAST_YEAR: 'Last financial year',
}
export type PeriodName = keyof typeof periodLabels

/** Month 0 is December of the year before. Day 0 is the last day of the month before. */
const iso = (year: number, month: number, day: number) =>
  new Date(Date.UTC(year, month - 1, day)).toISOString().slice(0, 10)

/** A financial year starts on 1 April. */
export function periodOf(name: PeriodName, today: string): Period {
  const [year = 0, month = 0] = today.split('-').map(Number)
  if (name === 'THIS_MONTH') return { from: iso(year, month, 1), to: iso(year, month + 1, 0) }
  if (name === 'LAST_MONTH') return { from: iso(year, month - 1, 1), to: iso(year, month, 0) }
  const start = (month >= 4 ? year : year - 1) - (name === 'LAST_YEAR' ? 1 : 0)
  return { from: iso(start, 4, 1), to: iso(start + 1, 3, 31) }
}
