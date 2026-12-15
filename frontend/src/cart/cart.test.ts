import { beforeEach, describe, expect, it } from 'vitest'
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

const product: Product = {
  id: 21,
  name: 'Test product',
  description: 'A product for cart tests',
  availableQuantity: 8,
  price: 12.5,
  categoryId: 1,
  categoryName: 'Test category',
  categoryDescription: 'For tests',
}

describe('cart operations', () => {
  beforeEach(() => {
    window.sessionStorage.clear()
  })

  it('adds and combines items while enforcing stock limits', () => {
    const first = addCartItem([], product, 2)
    const combined = addCartItem(first, product, 3)

    expect(combined).toHaveLength(1)
    expect(combined[0].quantity).toBe(5)
    expect(() => addCartItem(combined, product, 4)).toThrow(
      'Cart quantity cannot exceed available stock.',
    )
  })

  it('updates, removes, and totals cart items', () => {
    const secondProduct = { ...product, id: 22, price: 3 }
    const items: CartItem[] = [
      { product, quantity: 2 },
      { product: secondProduct, quantity: 1 },
    ]

    const updated = updateCartQuantity(items, product.id, 4)
    expect(cartTotal(updated)).toBe(53)
    expect(removeCartItem(updated, secondProduct.id)).toEqual([
      { product, quantity: 4 },
    ])
    expect(() => updateCartQuantity(items, product.id, 0)).toThrow(
      'Cart quantity must be a positive whole number.',
    )
  })

  it('persists cart data in session storage', () => {
    const items = [{ product, quantity: 2 }]
    writeCart(items)

    expect(readCart()).toEqual(items)
  })
})
