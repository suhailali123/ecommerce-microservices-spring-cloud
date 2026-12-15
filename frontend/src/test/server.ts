import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'

export const server = setupServer(
  http.get('http://localhost:8222/api/v1/products', () =>
    HttpResponse.json([]),
  ),
)
