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

const isoDay = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' })

/** Today's date in India as "2026-12-27", wherever the browser is. */
export const todayInIndia = () => isoDay.format(new Date())
