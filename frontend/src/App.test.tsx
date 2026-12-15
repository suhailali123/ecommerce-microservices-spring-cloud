import { render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import App from './App'
import { AuthContext, type AuthContextValue } from './auth/AuthProvider'

const authValue: AuthContextValue = {
  authenticated: false,
  initializing: false,
  profile: null,
  roles: [],
  error: null,
  login: vi.fn(async () => undefined),
  logout: vi.fn(async () => undefined),
  refreshToken: vi.fn(async () => undefined),
}

describe('App', () => {
  it('renders the home route', () => {
    const queryClient = new QueryClient()
    render(
      <QueryClientProvider client={queryClient}>
        <AuthContext.Provider value={authValue}>
          <App />
        </AuthContext.Provider>
      </QueryClientProvider>,
    )

    expect(screen.getByRole('heading', { name: 'Product catalog' })).toBeInTheDocument()
  })
})
