import { afterEach, expect, test, vi } from 'vitest'
import { formatDate, formatMonth, monthsAround, todayInIndia } from '@/lib/dates'
import { formatMoney } from '@/lib/money'

afterEach(() => vi.useRealTimers())

test('money uses Indian grouping and never loses a digit', () => {
  expect(formatMoney('1234567.80')).toBe('₹12,34,567.80')
  expect(formatMoney('0.0125')).toBe('₹0.0125')
  expect(formatMoney('-0.49')).toBe('-₹0.49')
  // As a floating point number, this would end in 2.
  expect(formatMoney('9007199254740993')).toMatch(/993\.00$/)
})

test('today changes at midnight in India', () => {
  vi.useFakeTimers()
  vi.setSystemTime('2026-12-26T18:29:59Z')
  expect(todayInIndia()).toBe('2026-12-26')
  vi.setSystemTime('2026-12-26T18:30:00Z')
  expect(todayInIndia()).toBe('2026-12-27')
  expect(formatDate('2026-12-27')).toBe('27 Dec 2026')
})

test('months go from a year ago to 3 months ahead, also across new year', () => {
  const months = monthsAround('2026-12-29')
  expect(months).toHaveLength(16)
  expect([months[0], months[12], months[15]]).toEqual(['2025-12-01', '2026-12-01', '2027-03-01'])
  expect(formatMonth('2026-12-01')).toBe('Dec 2026')
})
