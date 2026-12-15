import Keycloak, { type KeycloakProfile } from 'keycloak-js'
import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { AuthContext, type AuthContextValue } from './AuthContext'
import { registerAccessTokenProvider } from './tokenProvider'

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

function getStringClaim(claims: unknown, claimName: string) {
  if (typeof claims !== 'object' || claims === null) {
    return undefined
  }
  const value = Reflect.get(claims, claimName)
  return typeof value === 'string' ? value : undefined
}

export function AuthProvider({ children }: AuthProviderProps) {
  const keycloak = useMemo(() => createKeycloak(), [])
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
          const claims: unknown = keycloak.tokenParsed
          setProfile({
            id: keycloak.subject,
            username:
              getStringClaim(claims, 'preferred_username') ?? keycloak.subject,
            email: getStringClaim(claims, 'email'),
            firstName: getStringClaim(claims, 'given_name'),
            lastName: getStringClaim(claims, 'family_name'),
          })
          setRoles(keycloak.realmAccess?.roles ?? [])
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

    // Keycloak exposes these lifecycle handlers as mutable instance properties.
    // oxlint-disable-next-line react/immutability
    keycloak.onAuthLogout = () => {
      if (active) {
        setAuthenticated(false)
        setProfile(null)
        setRoles([])
      }
    }
    // oxlint-disable-next-line react/immutability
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
