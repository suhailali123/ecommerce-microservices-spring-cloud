import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import apiClient from '../api/client'
import { getRequestErrorMessage } from '../api/errors'
import { useToast } from '../components/ToastContext'
import type { ProductRequest } from '../types/api'

function AdminAddProduct() {
  const queryClient = useQueryClient()
  const notify = useToast()
  const [formError, setFormError] = useState<string | null>(null)
  const [form, setForm] = useState<ProductRequest>({
    name: '',
    description: '',
    availableQuantity: 0,
    price: 0,
    categoryId: 0,
  })
  const createProduct = useMutation({
    mutationFn: async (request: ProductRequest) => {
      const response = await apiClient.post<number>('/api/v1/products', request)
      return response.data
    },
    onSuccess: async (productId) => {
      await queryClient.invalidateQueries({ queryKey: ['products'] })
      notify(`Product ${productId} created.`)
      setForm({
        name: '',
        description: '',
        availableQuantity: 0,
        price: 0,
        categoryId: 0,
      })
      setFormError(null)
    },
    onError: (error: Error) => {
      const message = getRequestErrorMessage(error)
      setFormError(message)
      notify(`Could not create product: ${message}`, 'error')
    },
  })

  const updateForm = <K extends keyof ProductRequest>(
    key: K,
    value: ProductRequest[K],
  ) => {
    setForm((current) => ({ ...current, [key]: value }))
  }

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setFormError(null)
    createProduct.mutate(form)
  }

  return (
    <main className="mx-auto max-w-3xl px-6 py-10">
      <h1 className="text-3xl font-semibold">Add product</h1>
      <p className="mt-2 text-gray-600">
        Product creation is restricted to the ADMIN role.
      </p>
      <p className="mt-1 text-sm text-gray-600">
        Use an existing category ID; the backend has no category-list endpoint.
      </p>
      <form className="mt-6 space-y-4 rounded-lg border bg-white p-6" onSubmit={submit}>
        <label className="block">
          <span className="mb-1 block font-medium">Name</span>
          <input
            className="w-full rounded border border-gray-300 px-3 py-2"
            onChange={(event) => updateForm('name', event.target.value)}
            required
            value={form.name}
          />
        </label>
        <label className="block">
          <span className="mb-1 block font-medium">Description</span>
          <textarea
            className="w-full rounded border border-gray-300 px-3 py-2"
            onChange={(event) => updateForm('description', event.target.value)}
            required
            rows={4}
            value={form.description}
          />
        </label>
        <div className="grid gap-4 sm:grid-cols-3">
          <label className="block">
            <span className="mb-1 block font-medium">Available quantity</span>
            <input
              className="w-full rounded border border-gray-300 px-3 py-2"
              min={0.01}
              onChange={(event) =>
                updateForm('availableQuantity', Number(event.target.value))
              }
              required
              step="any"
              type="number"
              value={form.availableQuantity}
            />
          </label>
          <label className="block">
            <span className="mb-1 block font-medium">Price</span>
            <input
              className="w-full rounded border border-gray-300 px-3 py-2"
              min={0.01}
              onChange={(event) => updateForm('price', Number(event.target.value))}
              required
              step="0.01"
              type="number"
              value={form.price}
            />
          </label>
          <label className="block">
            <span className="mb-1 block font-medium">Category ID</span>
            <input
              className="w-full rounded border border-gray-300 px-3 py-2"
              min={1}
              onChange={(event) =>
                updateForm('categoryId', Number(event.target.value))
              }
              required
              step={1}
              type="number"
              value={form.categoryId}
            />
          </label>
        </div>
        {formError && (
          <p className="rounded bg-red-50 p-3 text-red-800" role="alert">
            {formError}
          </p>
        )}
        <button
          className="rounded bg-blue-700 px-4 py-2 font-semibold text-white hover:bg-blue-800 disabled:opacity-50"
          disabled={createProduct.isPending}
          type="submit"
        >
          {createProduct.isPending ? 'Creating…' : 'Create product'}
        </button>
      </form>
    </main>
  )
}

export default AdminAddProduct
