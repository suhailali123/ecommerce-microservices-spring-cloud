import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import apiClient from '../api/client'
import { getRequestErrorMessage } from '../api/errors'
import type { OrderSummary, Page } from '../types/api'

function MyOrders() {
  const [customerId, setCustomerId] = useState('')
  const [lookupId, setLookupId] = useState('')
  const ordersQuery = useQuery({
    queryKey: ['orders', lookupId],
    queryFn: async () => {
      const response = await apiClient.get<Page<OrderSummary>>('/api/v1/orders', {
        params: { customerId: lookupId, page: 0, size: 20 },
      })
      return response.data
    },
    enabled: lookupId.length > 0,
  })

  return (
    <main className="mx-auto max-w-5xl px-6 py-10">
      <h1 className="text-3xl font-semibold">Order history</h1>
      <p className="mt-2 text-gray-600">
        The order API filters by customer ID but does not link IDs to Keycloak
        users. Enter the customer ID whose orders you want to view.
      </p>
      <form
        className="mt-6 flex flex-wrap gap-3"
        onSubmit={(event) => {
          event.preventDefault()
          setLookupId(customerId.trim())
        }}
      >
        <input
          aria-label="Customer ID"
          className="min-w-0 flex-1 rounded border border-gray-300 px-3 py-2"
          onChange={(event) => setCustomerId(event.target.value)}
          required
          value={customerId}
        />
        <button
          className="rounded bg-blue-700 px-4 py-2 font-medium text-white hover:bg-blue-800"
          type="submit"
        >
          Load orders
        </button>
      </form>

      {ordersQuery.isFetching && (
        <div
          aria-label="Loading orders"
          className="mt-6 h-32 animate-pulse rounded-lg bg-gray-200"
        />
      )}
      {ordersQuery.isError && (
        <p className="mt-6 rounded bg-red-50 p-4 text-red-800" role="alert">
          Could not load orders: {getRequestErrorMessage(ordersQuery.error)}
        </p>
      )}
      {ordersQuery.data && (
        <div className="mt-6 overflow-x-auto rounded-lg border bg-white">
          <table className="w-full min-w-[36rem] text-left text-sm">
            <thead className="border-b bg-gray-50">
              <tr>
                <th className="p-3">Order</th>
                <th className="p-3">Reference</th>
                <th className="p-3">Payment method</th>
                <th className="p-3 text-right">Amount</th>
              </tr>
            </thead>
            <tbody className="divide-y">
              {ordersQuery.data.content.map((order) => (
                <tr key={order.id}>
                  <td className="p-3">{order.id}</td>
                  <td className="p-3">{order.reference}</td>
                  <td className="p-3">{order.paymentMethod.replaceAll('_', ' ')}</td>
                  <td className="p-3 text-right">{order.amount.toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {ordersQuery.data.content.length === 0 && (
            <p className="p-4 text-gray-600">No orders found for this customer.</p>
          )}
          <p className="border-t p-3 text-sm text-gray-600">
            {ordersQuery.data.totalElements} total order(s)
          </p>
        </div>
      )}
    </main>
  )
}

export default MyOrders
