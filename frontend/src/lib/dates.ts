const moment = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Kolkata',
})

/** Shows an exact moment (UTC from the API) in Indian time, wherever the browser is. */
export const formatMoment = (iso: string) => moment.format(new Date(iso))
