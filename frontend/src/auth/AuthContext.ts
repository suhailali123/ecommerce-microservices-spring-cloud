import { createContext, useContext } from 'react'
import type { KeycloakProfile } from 'keycloak-js'

export type AuthContextValue = {
  authenticated: boolean
  initializing: boolean
  profile: KeycloakProfile | null
  roles: string[]
  error: Error | null
  login: (redirectTo?: string) => Promise<void>
  logout: () => Promise<void>
  refreshToken: () => Promise<string | undefined>
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth() {
  const auth = useContext(AuthContext)
  if (!auth) {
    throw new Error('useAuth must be used within AuthProvider')
  }
  return auth
}
