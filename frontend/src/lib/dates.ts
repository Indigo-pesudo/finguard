const moment = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Kolkata',
})

/** Shows an exact moment (UTC from the API) in Indian time, wherever the browser is. */
export const formatMoment = (iso: string) => moment.format(new Date(iso))

const day = new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeZone: 'UTC' })

/** Shows a business date such as "2026-12-27". It has no time, so no time zone may shift it. */
export const formatDate = (date: string) => day.format(new Date(`${date}T00:00:00Z`))

const month = new Intl.DateTimeFormat('en-IN', { month: 'short', year: 'numeric', timeZone: 'UTC' })

/** Shows a month given as its first day: "2026-12-01" is "Dec 2026". */
export const formatMonth = (firstDay: string) => month.format(new Date(`${firstDay}T00:00:00Z`))

/** The first days of the 12 months before `today`, of its own month and of the 3 after it. */
export function monthsAround(today: string) {
  const [year = 0, thisMonth = 0] = today.split('-').map(Number)
  return Array.from({ length: 16 }, (_, index) =>
    new Date(Date.UTC(year, thisMonth - 1 - 12 + index, 1)).toISOString().slice(0, 10),
  )
}

const isoDay = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' })

/** Today's date in India as "2026-12-27", wherever the browser is. */
export const todayInIndia = () => isoDay.format(new Date())
