import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import apiClient from '../api/client'
import { getHttpStatus } from '../api/errors'
import { useCart } from '../cart/CartProvider'
import { useToast } from '../components/ToastProvider'
import type { Product } from '../types/api'

function Home() {
  const [search, setSearch] = useState('')
  const [quantities, setQuantities] = useState<Record<number, number>>({})
  const { add } = useCart()
  const notify = useToast()
  const productsQuery = useQuery({
    queryKey: ['products'],
    queryFn: async () => {
      const response = await apiClient.get<Product[]>('/api/v1/products')
      return response.data
    },
  })

  const products = (productsQuery.data ?? []).filter((product) => {
    const searchTerm = search.trim().toLowerCase()
    return (
      product.name.toLowerCase().includes(searchTerm) ||
      product.description.toLowerCase().includes(searchTerm) ||
      product.categoryName.toLowerCase().includes(searchTerm)
    )
  })

  const addProduct = (product: Product) => {
    try {
      add(product, quantities[product.id] ?? 1)
      notify(`${product.name} added to cart.`)
    } catch (error) {
      notify(
        error instanceof Error ? error.message : 'Unable to add product to cart.',
        'error',
      )
    }
  }

  return (
    <main className="mx-auto max-w-6xl px-6 py-10">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-3xl font-semibold">Product catalog</h1>
          <p className="mt-2 text-gray-600">Browse available products.</p>
        </div>
        <label className="w-full max-w-sm">
          <span className="sr-only">Search products</span>
          <input
            className="w-full rounded border border-gray-300 px-3 py-2"
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Search products"
            type="search"
            value={search}
          />
        </label>
      </div>

      {productsQuery.isPending && (
        <div
          aria-label="Loading products"
          className="mt-8 grid gap-5 sm:grid-cols-2 lg:grid-cols-3"
        >
          {Array.from({ length: 6 }, (_, index) => (
            <div className="h-52 animate-pulse rounded-lg bg-gray-200" key={index} />
          ))}
        </div>
      )}
      {productsQuery.isError && (
        <section className="mt-8 rounded border border-red-200 bg-red-50 p-5" role="alert">
          {getHttpStatus(productsQuery.error) === 401 ? (
            <>
              <p>Sign in is required to load the catalog.</p>
              <Link className="mt-2 inline-block font-medium text-blue-800 underline" to="/login">
                Sign in
              </Link>
            </>
          ) : (
            <p>Could not load products. Please try again later.</p>
          )}
        </section>
      )}
      {!productsQuery.isPending && !productsQuery.isError && products.length === 0 && (
        <p className="mt-8 text-gray-600">No matching products found.</p>
      )}
      {!productsQuery.isPending && !productsQuery.isError && products.length > 0 && (
        <div className="mt-8 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {products.map((product) => (
            <article
              className="flex flex-col rounded-lg border border-gray-200 bg-white p-5 shadow-sm"
              key={product.id}
            >
              <p className="text-sm font-medium text-blue-800">{product.categoryName}</p>
              <h2 className="mt-1 text-xl font-semibold">{product.name}</h2>
              <p className="mt-2 flex-1 text-sm text-gray-600">{product.description}</p>
              <p className="mt-4 text-lg font-semibold">
                {product.price.toLocaleString(undefined, {
                  style: 'currency',
                  currency: 'USD',
                })}
              </p>
              <p className="text-sm text-gray-500">
                Available: {product.availableQuantity}
              </p>
              <div className="mt-4 flex items-center gap-3">
                <label className="flex items-center gap-2 text-sm">
                  Qty
                  <input
                    className="w-20 rounded border border-gray-300 px-2 py-1"
                    max={Math.floor(product.availableQuantity)}
                    min={1}
                    onChange={(event) =>
                      setQuantities((current) => ({
                        ...current,
                        [product.id]: Number(event.target.value),
                      }))
                    }
                    type="number"
                    value={quantities[product.id] ?? 1}
                  />
                </label>
                <button
                  className="flex-1 rounded bg-blue-700 px-3 py-2 text-sm font-medium text-white hover:bg-blue-800 disabled:cursor-not-allowed disabled:opacity-50"
                  disabled={product.availableQuantity < 1}
                  onClick={() => addProduct(product)}
                  type="button"
                >
                  Add to cart
                </button>
              </div>
            </article>
          ))}
        </div>
      )}
    </main>
  )
}

export default Home
