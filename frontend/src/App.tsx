import { BrowserRouter, Outlet, Route, Routes } from 'react-router-dom'
import { RequireRole } from './auth/RequireRole'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { CartProvider } from './cart/CartProvider'
import Navbar from './components/Navbar'
import { ToastProvider } from './components/ToastProvider'
import AdminAddProduct from './pages/AdminAddProduct'
import Cart from './pages/Cart'
import Checkout from './pages/Checkout'
import CustomerProfile from './pages/CustomerProfile'
import Home from './pages/Home'
import Login from './pages/Login'
import MyOrders from './pages/MyOrders'
import NotFound from './pages/NotFound'

function AppLayout() {
  return (
    <>
      <Navbar />
      <Outlet />
    </>
  )
}

function App() {
  return (
    <CartProvider>
      <ToastProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route element={<AppLayout />}>
              <Route index element={<Home />} />
              <Route path="cart" element={<Cart />} />
              <Route
                path="checkout"
                element={
                  <ProtectedRoute>
                    <Checkout />
                  </ProtectedRoute>
                }
              />
              <Route
                path="customer"
                element={
                  <ProtectedRoute>
                    <CustomerProfile />
                  </ProtectedRoute>
                }
              />
              <Route
                path="orders"
                element={
                  <ProtectedRoute>
                    <MyOrders />
                  </ProtectedRoute>
                }
              />
              <Route
                path="admin/products/new"
                element={
                  <ProtectedRoute>
                    <RequireRole role="ADMIN">
                      <AdminAddProduct />
                    </RequireRole>
                  </ProtectedRoute>
                }
              />
              <Route path="*" element={<NotFound />} />
            </Route>
          </Routes>
        </BrowserRouter>
      </ToastProvider>
    </CartProvider>
  )
}

export default App
