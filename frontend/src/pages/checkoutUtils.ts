import { getHttpStatus, getRequestErrorMessage } from '../api/errors'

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
