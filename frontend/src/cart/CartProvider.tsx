import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from 'react'
import {
  addCartItem,
  cartTotal,
  readCart,
  removeCartItem,
  updateCartQuantity,
  writeCart,
  type CartItem,
} from './cart'
import type { Product } from '../types/api'

type CartContextValue = {
  items: CartItem[]
  total: number
  add: (product: Product, quantity: number) => void
  updateQuantity: (productId: number, quantity: number) => void
  remove: (productId: number) => void
  clear: () => void
}

const CartContext = createContext<CartContextValue | null>(null)

type CartProviderProps = {
  children: ReactNode
}

export function CartProvider({ children }: CartProviderProps) {
  const [items, setItems] = useState(readCart)

  useEffect(() => {
    writeCart(items)
  }, [items])

  const value: CartContextValue = {
    items,
    total: cartTotal(items),
    add: (product, quantity) =>
      setItems((current) => addCartItem(current, product, quantity)),
    updateQuantity: (productId, quantity) =>
      setItems((current) => updateCartQuantity(current, productId, quantity)),
    remove: (productId) =>
      setItems((current) => removeCartItem(current, productId)),
    clear: () => setItems([]),
  }

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>
}

export function useCart() {
  const cart = useContext(CartContext)
  if (!cart) {
    throw new Error('useCart must be used within CartProvider')
  }
  return cart
}
