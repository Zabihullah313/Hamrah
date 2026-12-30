import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "GET",
    "path": "/restaurants",
    "roles": [
      "CUSTOMER"
    ]
  },
  {
    "method": "GET",
    "path": "/restaurants/:id/menu",
    "roles": [
      "CUSTOMER",
      "RESTAURANT"
    ]
  },
  {
    "method": "GET",
    "path": "/restaurants/me",
    "roles": [
      "RESTAURANT"
    ]
  },
  {
    "method": "PATCH",
    "path": "/restaurants/me",
    "roles": [
      "RESTAURANT"
    ]
  }
]
