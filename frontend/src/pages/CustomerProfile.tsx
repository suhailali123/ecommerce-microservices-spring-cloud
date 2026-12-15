import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import apiClient from '../api/client'
import { getRequestErrorMessage } from '../api/errors'
import type { Customer } from '../types/api'

function CustomerProfile() {
  const [customerId, setCustomerId] = useState('')
  const [lookupId, setLookupId] = useState('')
  const customerQuery = useQuery({
    queryKey: ['customer', lookupId],
    queryFn: async () => {
      const response = await apiClient.get<Customer>(
        `/api/v1/customers/${encodeURIComponent(lookupId)}`,
      )
      return response.data
    },
    enabled: lookupId.length > 0,
  })

  return (
    <main className="mx-auto max-w-3xl px-6 py-10">
      <h1 className="text-3xl font-semibold">Customer profile lookup</h1>
      <p className="mt-2 text-gray-600">
        The API has no current-user profile route. Enter an existing customer ID
        to load its real customer-service record.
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
          Find customer
        </button>
      </form>

      {customerQuery.isFetching && (
        <div
          aria-label="Loading customer"
          className="mt-6 h-36 animate-pulse rounded-lg bg-gray-200"
        />
      )}
      {customerQuery.isError && (
        <p className="mt-6 rounded bg-red-50 p-4 text-red-800" role="alert">
          Could not load customer: {getRequestErrorMessage(customerQuery.error)}
        </p>
      )}
      {customerQuery.data && (
        <article className="mt-6 rounded-lg border bg-white p-6">
          <h2 className="text-xl font-semibold">
            {customerQuery.data.firstname} {customerQuery.data.lastname}
          </h2>
          <dl className="mt-4 grid gap-2 sm:grid-cols-[8rem_1fr]">
            <dt className="font-medium">Customer ID</dt>
            <dd>{customerQuery.data.id}</dd>
            <dt className="font-medium">Email</dt>
            <dd>{customerQuery.data.email}</dd>
            {customerQuery.data.address && (
              <>
                <dt className="font-medium">Address</dt>
                <dd>
                  {customerQuery.data.address.street}{' '}
                  {customerQuery.data.address.houseNumber},{' '}
                  {customerQuery.data.address.zipCode}
                </dd>
              </>
            )}
          </dl>
        </article>
      )}
    </main>
  )
}

export default CustomerProfile
