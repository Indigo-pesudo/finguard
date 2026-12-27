const rupees = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  minimumFractionDigits: 2,
  // Unit prices can have four.
  maximumFractionDigits: 4,
})

/** Shows an amount from the API, such as "1061.99". It stays text, so no digit is lost. Never calculate with money here. */
export const formatMoney = (amount: string) => rupees.format(amount as `${number}`)
