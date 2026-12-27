import { Link, useLocation } from 'react-router'
import { FormField } from '@/components/FormField'
import { useLogin } from '@/features/auth/api'
import { AuthForm } from '@/features/auth/AuthForm'
import { formErrors } from '@/features/auth/formErrors'

export function LoginPage() {
  const login = useLogin()
  const location = useLocation()
  const errors = formErrors(login.error)
  return (
    <AuthForm
      title="Log in"
      submitLabel="Log in"
      pending={login.isPending}
      error={errors.form}
      onSubmit={({ email = '', password = '' }) => login.mutate({ email, password })}
      footer={
        <>
          New to FinGuard?{' '}
          <Link to="/register" state={location.state} className="text-foreground underline">
            Create an account
          </Link>
        </>
      }
    >
      <FormField label="Email" name="email" type="email" autoComplete="username" error={errors.fields.email} />
      <FormField
        label="Password"
        name="password"
        type="password"
        autoComplete="current-password"
        error={errors.fields.password}
      />
    </AuthForm>
  )
}
