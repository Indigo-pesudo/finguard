import { Link, useLocation } from 'react-router'
import { FormField } from '@/components/FormField'
import { useRegister } from '@/features/auth/api'
import { AuthForm } from '@/features/auth/AuthForm'
import { formErrors } from '@/features/auth/formErrors'

export function RegisterPage() {
  const register = useRegister()
  const location = useLocation()
  const errors = formErrors(register.error)
  return (
    <AuthForm
      title="Create an account"
      submitLabel="Create account"
      pending={register.isPending}
      error={errors.form}
      onSubmit={({ displayName = '', email = '', password = '' }) =>
        register.mutate({ displayName, email, password })
      }
      footer={
        <>
          Already have an account?{' '}
          <Link to="/login" state={location.state} className="text-foreground underline">
            Log in
          </Link>
        </>
      }
    >
      <FormField label="Your name" name="displayName" autoComplete="name" error={errors.fields.displayName} />
      <FormField label="Email" name="email" type="email" autoComplete="username" error={errors.fields.email} />
      <FormField
        label="Password"
        name="password"
        type="password"
        autoComplete="new-password"
        hint="At least 12 characters. A few unrelated words work well."
        error={errors.fields.password}
      />
    </AuthForm>
  )
}
