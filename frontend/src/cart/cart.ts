import type { Product } from '../types/api'

export type CartItem = {
  product: Product
  quantity: number
}

export type CartStorage = Pick<Storage, 'getItem' | 'setItem'>

const CART_STORAGE_KEY = 'ecommerce-cart'

function isProduct(value: unknown): value is Product {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const product = value as Partial<Product>
  return (
    typeof product.id === 'number' &&
    typeof product.name === 'string' &&
    typeof product.description === 'string' &&
    typeof product.availableQuantity === 'number' &&
    typeof product.price === 'number' &&
    typeof product.categoryId === 'number' &&
    typeof product.categoryName === 'string' &&
    typeof product.categoryDescription === 'string'
  )
}

function isCartItem(value: unknown): value is CartItem {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const item = value as Partial<CartItem>
  return (
    isProduct(item.product) &&
    typeof item.quantity === 'number' &&
    Number.isInteger(item.quantity) &&
    item.quantity > 0
  )
}

export function readCart(storage: CartStorage = window.sessionStorage) {
  const saved = storage.getItem(CART_STORAGE_KEY)
  if (!saved) {
    return []
  }

  const parsed: unknown = JSON.parse(saved)
  if (!Array.isArray(parsed) || !parsed.every(isCartItem)) {
    throw new Error('Saved cart data is invalid. Clear this tab’s session storage.')
  }
  return parsed
}

export function writeCart(items: CartItem[], storage: CartStorage = window.sessionStorage) {
  storage.setItem(CART_STORAGE_KEY, JSON.stringify(items))
}

export function addCartItem(
  items: CartItem[],
  product: Product,
  quantity: number,
) {
  if (!Number.isInteger(quantity) || quantity < 1) {
    throw new Error('Cart quantity must be a positive whole number.')
  }
  if (quantity > product.availableQuantity) {
    throw new Error('Cart quantity cannot exceed available stock.')
  }

  const existing = items.find((item) => item.product.id === product.id)
  if (!existing) {
    return [...items, { product, quantity }]
  }

  const combinedQuantity = existing.quantity + quantity
  if (combinedQuantity > product.availableQuantity) {
    throw new Error('Cart quantity cannot exceed available stock.')
  }
  return items.map((item) =>
    item.product.id === product.id
      ? { product, quantity: combinedQuantity }
      : item,
  )
}

export function updateCartQuantity(
  items: CartItem[],
  productId: number,
  quantity: number,
) {
  if (!Number.isInteger(quantity) || quantity < 1) {
    throw new Error('Cart quantity must be a positive whole number.')
  }
  return items.map((item) => {
    if (item.product.id !== productId) {
      return item
    }
    if (quantity > item.product.availableQuantity) {
      throw new Error('Cart quantity cannot exceed available stock.')
    }
    return { ...item, quantity }
  })
}

export function removeCartItem(items: CartItem[], productId: number) {
  return items.filter((item) => item.product.id !== productId)
}

export function cartTotal(items: CartItem[]) {
  return items.reduce((total, item) => total + item.product.price * item.quantity, 0)
}
