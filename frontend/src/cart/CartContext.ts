import { createContext, useContext } from 'react'
import type { Product } from '../types/api'
import type { CartItem } from './cart'

export type CartContextValue = {
  items: CartItem[]
  total: number
  add: (product: Product, quantity: number) => void
  updateQuantity: (productId: number, quantity: number) => void
  remove: (productId: number) => void
  clear: () => void
}

export const CartContext = createContext<CartContextValue | null>(null)

export function useCart() {
  const cart = useContext(CartContext)
  if (!cart) {
    throw new Error('useCart must be used within CartProvider')
  }
  return cart
}
