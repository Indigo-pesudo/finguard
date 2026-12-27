import { Outlet } from 'react-router'

export function Layout() {
  return (
    <div className="mx-auto min-h-screen max-w-5xl px-6 py-8">
      <header className="border-b pb-4 text-lg font-semibold">FinGuard</header>
      <main className="py-8">
        <Outlet />
      </main>
    </div>
  )
}
