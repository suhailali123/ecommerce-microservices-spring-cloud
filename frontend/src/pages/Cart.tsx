import { Link } from 'react-router-dom'
import { useCart } from '../cart/CartContext'

function Cart() {
  const { items, total, updateQuantity, remove } = useCart()

  return (
    <main className="mx-auto max-w-5xl px-6 py-10">
      <h1 className="text-3xl font-semibold">Your cart</h1>
      {items.length === 0 ? (
        <section className="mt-6 rounded-lg border bg-white p-6">
          <p className="text-gray-600">Your cart is empty.</p>
          <Link className="mt-4 inline-block text-blue-800 underline" to="/">
            Browse products
          </Link>
        </section>
      ) : (
        <>
          <div className="mt-6 divide-y rounded-lg border bg-white">
            {items.map(({ product, quantity }) => (
              <article
                className="flex flex-wrap items-center justify-between gap-4 p-5"
                key={product.id}
              >
                <div>
                  <h2 className="font-semibold">{product.name}</h2>
                  <p className="text-sm text-gray-600">
                    {product.price.toFixed(2)} each
                  </p>
                </div>
                <div className="flex items-center gap-3">
                  <label className="flex items-center gap-2 text-sm">
                    Qty
                    <input
                      className="w-20 rounded border border-gray-300 px-2 py-1"
                      max={Math.floor(product.availableQuantity)}
                      min={1}
                      onChange={(event) => {
                        const rawQuantity = event.target.value
                        const nextQuantity = Number(rawQuantity)
                        if (
                          rawQuantity &&
                          Number.isInteger(nextQuantity) &&
                          nextQuantity > 0 &&
                          nextQuantity <= product.availableQuantity
                        ) {
                          updateQuantity(product.id, nextQuantity)
                        }
                      }}
                      type="number"
                      value={quantity}
                    />
                  </label>
                  <p className="w-24 text-right font-medium">
                    {(product.price * quantity).toFixed(2)}
                  </p>
                  <button
                    className="text-sm text-red-700 underline"
                    onClick={() => remove(product.id)}
                    type="button"
                  >
                    Remove
                  </button>
                </div>
              </article>
            ))}
          </div>
          <div className="mt-6 flex items-center justify-between">
            <p className="text-lg font-semibold">Total: {total.toFixed(2)}</p>
            <Link
              className="rounded bg-blue-700 px-4 py-2 font-medium text-white hover:bg-blue-800"
              to="/checkout"
            >
              Continue to checkout
            </Link>
          </div>
        </>
      )}
    </main>
  )
}

export default Cart
