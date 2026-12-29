/**
 * Text for a CSV file that spreadsheets open safely. They run a cell that starts with one of these signs as a formula,
 * and the text can come from anyone, so such a cell gets an apostrophe in front.
 */
export function toCsv(rows: string[][]) {
  const cell = (text: string) => `"${(/^[=+\-@\t\r\n]/.test(text) ? `'${text}` : text).replaceAll('"', '""')}"`
  // Excel needs the mark at the start to recognise UTF-8.
  return `\uFEFF${rows.map((row) => `${row.map(cell).join(',')}\r\n`).join('')}`
}

export function download(name: string, text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.click()
  URL.revokeObjectURL(url)
}
