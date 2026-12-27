import { render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { expect, test } from 'vitest'
import { routes } from '@/app/routes'

function renderAt(path: string) {
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: [path] })} />)
}

test('shows the home page', () => {
  renderAt('/')
  expect(screen.getByRole('heading', { name: 'Project foundation' })).toBeInTheDocument()
})

test('shows a not-found page with a link home', () => {
  renderAt('/missing')
  expect(screen.getByRole('heading', { name: 'Page not found' })).toBeInTheDocument()
  expect(screen.getByRole('link', { name: 'Go to home' })).toHaveAttribute('href', '/')
})
