import { expect, test } from 'vitest'
import { periodOf } from '@/lib/periods'

test('months have the right last day, also across a new year and in a leap year', () => {
  expect(periodOf('THIS_MONTH', '2026-12-27')).toEqual({ from: '2026-12-01', to: '2026-12-31' })
  expect(periodOf('LAST_MONTH', '2027-01-31')).toEqual({ from: '2026-12-01', to: '2026-12-31' })
  expect(periodOf('LAST_MONTH', '2028-03-31')).toEqual({ from: '2028-02-01', to: '2028-02-29' })
})

test('financial years run from April to March', () => {
  expect(periodOf('THIS_YEAR', '2027-03-31')).toEqual({ from: '2026-04-01', to: '2027-03-31' })
  expect(periodOf('THIS_YEAR', '2027-04-01')).toEqual({ from: '2027-04-01', to: '2028-03-31' })
  expect(periodOf('LAST_YEAR', '2026-12-27')).toEqual({ from: '2025-04-01', to: '2026-03-31' })
})
