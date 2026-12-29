import { expect, test } from 'vitest'
import { toCsv } from '@/lib/csv'

test('quotes every cell and makes formulas harmless', () => {
  expect(toCsv([['Row', 'Value'], ['2', 'Shah, "Mehta"\nand Sons']])).toBe(
    '\uFEFF"Row","Value"\r\n"2","Shah, ""Mehta""\nand Sons"\r\n',
  )
  for (const sign of ['=', '+', '-', '@', '\t', '\r', '\n']) {
    expect(toCsv([[`${sign}SUM(A1)`]])).toBe(`\uFEFF"'${sign}SUM(A1)"\r\n`)
  }
  expect(toCsv([['a=b', '']])).toBe('\uFEFF"a=b",""\r\n')
})
