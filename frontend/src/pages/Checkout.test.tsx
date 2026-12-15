import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { delay, http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it } from 'vitest'
import { CartProvider } from '../cart/CartProvider'
import { writeCart } from '../cart/cart'
import { ToastProvider } from '../components/ToastProvider'
import { server } from '../test/server'
import type { Product } from '../types/api'
import Checkout from './Checkout'

const product: Product = {
  id: 21,
  name: 'Test product',
  description: 'A product for checkout tests',
  availableQuantity: 5,
  price: 12.5,
  categoryId: 1,
  categoryName: 'Test category',
  categoryDescription: 'For tests',
}

const orderEndpoint = 'http://localhost:8222/api/v1/orders'

function renderCheckout() {
  return render(
    <MemoryRouter>
      <CartProvider>
        <ToastProvider>
          <Checkout />
        </ToastProvider>
      </CartProvider>
    </MemoryRouter>,
  )
}

function submitForm() {
  fireEvent.change(screen.getByLabelText('Customer ID'), {
    target: { value: 'customer-7' },
  })
  const form = screen.getByRole('button', { name: 'Place order' }).closest('form')
  if (!form) {
    throw new Error('Checkout form is missing')
  }
  fireEvent.submit(form)
}

describe('checkout form', () => {
  beforeEach(() => {
    window.sessionStorage.clear()
    writeCart([{ product, quantity: 2 }])
  })

  it('sends the verified order contract and disables submission while pending', async () => {
    let submittedBody: unknown
    server.use(
      http.post(orderEndpoint, async ({ request }) => {
        submittedBody = await request.json()
        await delay(100)
        return HttpResponse.json(42)
      }),
    )

    renderCheckout()
    submitForm()

    expect(screen.getByRole('button', { name: 'Placing order…' })).toBeDisabled()
    await screen.findByRole('status')
    await waitFor(() => {
      expect(submittedBody).toMatchObject({
        reference: expect.stringMatching(/^ORD-/),
        amount: 25,
        paymentMethod: 'CREDIT_CARD',
        customerId: 'customer-7',
        products: [{ productId: 21, quantity: 2 }],
      })
    })
  })

  it.each([
    [400, 'The order was rejected. Check the customer ID, product stock, and order details.'],
    [401, 'Your session expired. Sign in again before placing this order.'],
    [403, 'You do not have permission to place this order.'],
    [503, 'A backend service is temporarily unavailable. Please try again shortly.'],
  ])('shows a clear message when the order endpoint returns %s', async (status, message) => {
    server.use(
      http.post(orderEndpoint, () =>
        HttpResponse.json({ message: 'request failed' }, { status }),
      ),
    )
    renderCheckout()
    submitForm()

    expect(await screen.findByText(message, { selector: 'p' })).toBeInTheDocument()
  })
})
