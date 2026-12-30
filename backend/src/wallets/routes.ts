import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "GET",
    "path": "/wallet",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  },
  {
    "method": "POST",
    "path": "/wallet/top-ups",
    "roles": [
      "CUSTOMER"
    ]
  }
]
