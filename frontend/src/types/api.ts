export type Product = {
  id: number
  name: string
  description: string
  availableQuantity: number
  price: number
  categoryId: number
  categoryName: string
  categoryDescription: string
}

export type ProductRequest = {
  name: string
  description: string
  availableQuantity: number
  price: number
  categoryId: number
}

export type Address = {
  street: string
  houseNumber: string
  zipCode: string
}

export type Customer = {
  id: string
  firstname: string
  lastname: string
  email: string
  address: Address | null
}

export type PaymentMethod =
  | 'PAYPAL'
  | 'CREDIT_CARD'
  | 'VISA'
  | 'MASTER_CARD'
  | 'BITCOIN'

export type OrderRequest = {
  reference: string
  amount: number
  paymentMethod: PaymentMethod
  customerId: string
  products: { productId: number; quantity: number }[]
}

export type OrderSummary = {
  id: number
  reference: string
  amount: number
  paymentMethod: PaymentMethod
  customerId: string
}

export type Page<T> = {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}
