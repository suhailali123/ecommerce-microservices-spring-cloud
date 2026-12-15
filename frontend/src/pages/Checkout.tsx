import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import apiClient from '../api/client'
import { getHttpStatus, getRequestErrorMessage } from '../api/errors'
import { useCart } from '../cart/CartProvider'
import { useToast } from '../components/ToastProvider'
import type { OrderRequest, PaymentMethod } from '../types/api'

const paymentMethods: PaymentMethod[] = [
  'PAYPAL',
  'CREDIT_CARD',
  'VISA',
  'MASTER_CARD',
  'BITCOIN',
]

export function createOrderReference() {
  return `ORD-${globalThis.crypto.randomUUID()}`
}

export function checkoutErrorMessage(error: unknown) {
  switch (getHttpStatus(error)) {
    case 400:
      return 'The order was rejected. Check the customer ID, product stock, and order details.'
    case 401:
      return 'Your session expired. Sign in again before placing this order.'
    case 403:
      return 'You do not have permission to place this order.'
    case 503:
      return 'A backend service is temporarily unavailable. Please try again shortly.'
    default:
      return `Could not place the order: ${getRequestErrorMessage(error)}`
  }
}

function Checkout() {
  const { items, total, clear } = useCart()
  const notify = useToast()
  const navigate = useNavigate()
  const [customerId, setCustomerId] = useState('')
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>('CREDIT_CARD')
  const [submitting, setSubmitting] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  const submitOrder = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setErrorMessage(null)
    setSubmitting(true)

    const request: OrderRequest = {
      reference: createOrderReference(),
      amount: total,
      paymentMethod,
      customerId: customerId.trim(),
      products: items.map(({ product, quantity }) => ({
        productId: product.id,
        quantity,
      })),
    }

    try {
      const response = await apiClient.post<number>('/api/v1/orders', request)
      notify(`Order ${request.reference} was placed. Order ID: ${response.data}.`)
      clear()
      navigate('/')
    } catch (error) {
      const message = checkoutErrorMessage(error)
      setErrorMessage(message)
      notify(message, 'error')
    } finally {
      setSubmitting(false)
    }
  }

  if (items.length === 0) {
    return (
      <main className="mx-auto max-w-3xl px-6 py-10">
        <h1 className="text-3xl font-semibold">Checkout</h1>
        <p className="mt-4 text-gray-600">Your cart is empty.</p>
        <Link className="mt-4 inline-block text-blue-800 underline" to="/">
          Browse products
        </Link>
      </main>
    )
  }

  return (
    <main className="mx-auto max-w-3xl px-6 py-10">
      <h1 className="text-3xl font-semibold">Checkout</h1>
      <form className="mt-6 space-y-5 rounded-lg border bg-white p-6" onSubmit={submitOrder}>
        <label className="block">
          <span className="mb-1 block font-medium">Customer ID</span>
          <input
            autoComplete="off"
            className="w-full rounded border border-gray-300 px-3 py-2"
            onChange={(event) => setCustomerId(event.target.value)}
            required
            value={customerId}
          />
          <span className="mt-1 block text-sm text-gray-500">
            Use an existing customer ID from the customer service.
          </span>
        </label>
        <label className="block">
          <span className="mb-1 block font-medium">Payment method</span>
          <select
            className="w-full rounded border border-gray-300 px-3 py-2"
            onChange={(event) =>
              setPaymentMethod(event.target.value as PaymentMethod)
            }
            value={paymentMethod}
          >
            {paymentMethods.map((method) => (
              <option key={method} value={method}>
                {method.replaceAll('_', ' ')}
              </option>
            ))}
          </select>
        </label>
        <div className="rounded bg-gray-50 p-4">
          <p className="font-medium">Order total: {total.toFixed(2)}</p>
          <p className="mt-1 text-sm text-gray-600">
            The backend recalculates the total using current product prices.
          </p>
        </div>
        {errorMessage && (
          <p className="rounded bg-red-50 p-3 text-red-800" role="alert">
            {errorMessage}
          </p>
        )}
        <button
          className="w-full rounded bg-blue-700 px-4 py-3 font-semibold text-white hover:bg-blue-800 disabled:cursor-not-allowed disabled:opacity-50"
          disabled={submitting}
          type="submit"
        >
          {submitting ? 'Placing order…' : 'Place order'}
        </button>
      </form>
    </main>
  )
}

export default Checkout
