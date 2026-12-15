import { Navigate, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import { useAuth } from './AuthProvider'

type ProtectedRouteProps = {
  children: ReactNode
}

export function ProtectedRoute({ children }: ProtectedRouteProps) {
  const { authenticated, initializing } = useAuth()
  const location = useLocation()

  if (initializing) {
    return (
      <main className="mx-auto max-w-5xl animate-pulse p-8">
        <div className="h-8 w-48 rounded bg-gray-200" />
      </main>
    )
  }

  if (!authenticated) {
    return (
      <Navigate
        to="/login"
        replace
        state={{ from: `${location.pathname}${location.search}` }}
      />
    )
  }

  return children
}
