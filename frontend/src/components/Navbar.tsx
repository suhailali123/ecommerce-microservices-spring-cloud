import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'
import { hasRole } from '../auth/roles'
import { useCart } from '../cart/CartProvider'

function Navbar() {
  const { authenticated, profile, roles, login, logout } = useAuth()
  const { items } = useCart()

  return (
    <header className="border-b bg-white">
      <nav className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-6 py-4">
        <Link className="text-xl font-bold text-blue-800" to="/">
          E-commerce
        </Link>
        <div className="flex flex-wrap items-center gap-4 text-sm">
          <Link className="hover:text-blue-700" to="/">
            Products
          </Link>
          <Link className="hover:text-blue-700" to="/cart">
            Cart ({items.reduce((count, item) => count + item.quantity, 0)})
          </Link>
          {authenticated && (
            <>
              <Link className="hover:text-blue-700" to="/customer">
                Customer
              </Link>
              <Link className="hover:text-blue-700" to="/orders">
                My orders
              </Link>
              {hasRole(roles, 'ADMIN') && (
                <Link className="hover:text-blue-700" to="/admin/products/new">
                  Add product
                </Link>
              )}
              <span className="text-gray-600">
                {profile?.username ?? profile?.email ?? 'Signed in'} (
                {roles.map((role) => role.toUpperCase()).join(', ')})
              </span>
              <button
                className="rounded border border-gray-300 px-3 py-1.5 hover:bg-gray-50"
                onClick={() => void logout()}
                type="button"
              >
                Log out
              </button>
            </>
          )}
          {!authenticated && (
            <button
              className="rounded bg-blue-700 px-3 py-1.5 text-white hover:bg-blue-800"
              onClick={() => void login(window.location.pathname)}
              type="button"
            >
              Log in
            </button>
          )}
        </div>
      </nav>
    </header>
  )
}

export default Navbar
