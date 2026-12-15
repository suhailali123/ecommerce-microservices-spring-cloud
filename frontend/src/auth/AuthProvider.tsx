import Keycloak, { type KeycloakProfile } from 'keycloak-js'
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { registerAccessTokenProvider } from './tokenProvider'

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

type AuthProviderProps = {
  children: ReactNode
}

function createKeycloak() {
  return new Keycloak({
    url: import.meta.env.VITE_KEYCLOAK_URL || 'http://localhost:9098',
    realm: import.meta.env.VITE_KEYCLOAK_REALM || 'ecommerce',
    clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || 'ecommerce-client',
  })
}

export function AuthProvider({ children }: AuthProviderProps) {
  const [keycloak] = useState(createKeycloak)
  const [authenticated, setAuthenticated] = useState(false)
  const [initializing, setInitializing] = useState(true)
  const [profile, setProfile] = useState<KeycloakProfile | null>(null)
  const [roles, setRoles] = useState<string[]>([])
  const [error, setError] = useState<Error | null>(null)
  const initializationRef = useRef<Promise<boolean> | null>(null)

  const refreshToken = useCallback(async () => {
    if (!keycloak.authenticated) {
      return undefined
    }

    await keycloak.updateToken(30)
    return keycloak.token
  }, [keycloak])

  useEffect(() => {
    let active = true
    registerAccessTokenProvider(refreshToken)

    if (!initializationRef.current) {
      initializationRef.current = keycloak.init({
        onLoad: 'check-sso',
        pkceMethod: 'S256',
        checkLoginIframe: false,
      })
    }

    void initializationRef.current
      .then(async (isAuthenticated) => {
        if (!active) {
          return
        }

        setAuthenticated(isAuthenticated)
        if (isAuthenticated) {
          const [userProfile] = await Promise.all([
            keycloak.loadUserProfile(),
          ])
          if (active) {
            setProfile(userProfile)
            setRoles(keycloak.realmAccess?.roles ?? [])
          }
        }
      })
      .catch((cause: unknown) => {
        if (active) {
          setError(
            cause instanceof Error
              ? cause
              : new Error('Unable to initialize Keycloak'),
          )
        }
      })
      .finally(() => {
        if (active) {
          setInitializing(false)
        }
      })

    keycloak.onAuthLogout = () => {
      if (active) {
        setAuthenticated(false)
        setProfile(null)
        setRoles([])
      }
    }
    keycloak.onTokenExpired = () => {
      void refreshToken().catch((cause: unknown) => {
        if (active) {
          setError(
            cause instanceof Error ? cause : new Error('Token refresh failed'),
          )
        }
      })
    }

    return () => {
      active = false
      registerAccessTokenProvider(undefined)
    }
  }, [keycloak, refreshToken])

  const login = useCallback(
    async (redirectTo = '/') => {
      const redirectUri = new URL(redirectTo, window.location.origin).toString()
      await keycloak.login({ redirectUri })
    },
    [keycloak],
  )

  const logout = useCallback(async () => {
    await keycloak.logout({ redirectUri: window.location.origin })
  }, [keycloak])

  const value: AuthContextValue = {
    authenticated,
    initializing,
    profile,
    roles,
    error,
    login,
    logout,
    refreshToken,
  }

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const auth = useContext(AuthContext)
  if (!auth) {
    throw new Error('useAuth must be used within AuthProvider')
  }
  return auth
}
