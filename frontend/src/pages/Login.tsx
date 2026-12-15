import { useLocation } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'

type LoginLocationState = {
  from?: string
}

function Login() {
  const { login, initializing, error } = useAuth()
  const location = useLocation()
  const state = location.state as LoginLocationState | null

  return (
    <main className="mx-auto flex min-h-screen max-w-lg flex-col justify-center px-6">
      <h1 className="text-3xl font-semibold">Sign in</h1>
      <p className="mt-2 text-gray-600">
        Sign in with your e-commerce account to continue.
      </p>
      {error && (
        <p className="mt-4 text-red-700" role="alert">
          Authentication error: {error.message}
        </p>
      )}
      <button
        className="mt-6 rounded bg-blue-700 px-4 py-2 font-medium text-white hover:bg-blue-800 disabled:opacity-50"
        disabled={initializing}
        onClick={() => void login(state?.from ?? '/')}
        type="button"
      >
        {initializing ? 'Checking session…' : 'Continue with Keycloak'}
      </button>
    </main>
  )
}

export default Login
