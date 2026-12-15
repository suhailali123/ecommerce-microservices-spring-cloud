import { Link } from 'react-router-dom'

function NotFound() {
  return (
    <main className="mx-auto max-w-3xl px-6 py-20 text-center">
      <p className="font-semibold text-blue-800">404</p>
      <h1 className="mt-2 text-3xl font-semibold">Page not found</h1>
      <p className="mt-3 text-gray-600">The page you requested does not exist.</p>
      <Link className="mt-6 inline-block text-blue-800 underline" to="/">
        Return to the catalog
      </Link>
    </main>
  )
}

export default NotFound
