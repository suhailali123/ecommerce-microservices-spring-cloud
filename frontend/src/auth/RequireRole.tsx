import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from './AuthProvider'
import { hasRole } from './roles'

type RequireRoleProps = {
  role: string
  children: ReactNode
}

export function RequireRole({ role, children }: RequireRoleProps) {
  const { authenticated, initializing, roles } = useAuth()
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

  if (!hasRole(roles, role)) {
    return (
      <main className="mx-auto max-w-5xl p-8" role="alert">
        <h1 className="text-2xl font-semibold">Access denied</h1>
        <p className="mt-2 text-gray-600">This page requires the {role} role.</p>
      </main>
    )
  }

  return children
}
