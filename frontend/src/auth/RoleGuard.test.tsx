import { render, screen } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { AuthContext, type AuthContextValue } from './AuthContext'
import { ProtectedRoute } from './ProtectedRoute'
import { RequireRole } from './RequireRole'

function renderWithAuth(
  auth: Partial<AuthContextValue>,
  route: ReactNode,
) {
  const value: AuthContextValue = {
    authenticated: true,
    initializing: false,
    profile: null,
    roles: [],
    error: null,
    login: vi.fn(async () => undefined),
    logout: vi.fn(async () => undefined),
    refreshToken: vi.fn(async () => undefined),
    ...auth,
  }

  return render(
    <MemoryRouter initialEntries={['/protected']}>
      <AuthContext.Provider value={value}>{route}</AuthContext.Provider>
    </MemoryRouter>,
  )
}

describe('route guards', () => {
  it('allows ADMIN regardless of the role name casing', () => {
    renderWithAuth(
      { roles: ['admin'] },
      <RequireRole role="ADMIN">
        <p>Admin content</p>
      </RequireRole>,
    )

    expect(screen.getByText('Admin content')).toBeInTheDocument()
  })

  it('denies users without the required role', () => {
    renderWithAuth(
      { roles: ['user'] },
      <RequireRole role="ADMIN">
        <p>Admin content</p>
      </RequireRole>,
    )

    expect(screen.getByRole('alert')).toHaveTextContent('Access denied')
    expect(screen.queryByText('Admin content')).not.toBeInTheDocument()
  })

  it('redirects unauthenticated users to the login route', () => {
    const auth: AuthContextValue = {
      authenticated: false,
      initializing: false,
      profile: null,
      roles: [],
      error: null,
      login: vi.fn(async () => undefined),
      logout: vi.fn(async () => undefined),
      refreshToken: vi.fn(async () => undefined),
    }

    render(
      <MemoryRouter initialEntries={['/protected']}>
        <AuthContext.Provider value={auth}>
          <Routes>
            <Route
              path="/protected"
              element={
                <ProtectedRoute>
                  <p>Protected content</p>
                </ProtectedRoute>
              }
            />
            <Route path="/login" element={<p>Login route</p>} />
          </Routes>
        </AuthContext.Provider>
      </MemoryRouter>,
    )

    expect(screen.getByText('Login route')).toBeInTheDocument()
  })
})
