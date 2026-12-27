import { useCurrentUser } from '@/features/auth/api'

export function HomePage() {
  const { data: user } = useCurrentUser()
  return (
    <>
      <h1 className="text-2xl font-semibold">Welcome, {user?.displayName}</h1>
      <p className="mt-2 text-muted-foreground">You are logged in. Business features arrive in later phases.</p>
    </>
  )
}
