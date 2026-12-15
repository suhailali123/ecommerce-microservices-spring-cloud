import { useEffect, useState, type ReactNode } from 'react'
import {
  addCartItem,
  cartTotal,
  readCart,
  removeCartItem,
  updateCartQuantity,
  writeCart,
} from './cart'
import { CartContext, type CartContextValue } from './CartContext'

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
