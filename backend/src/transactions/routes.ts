import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "GET",
    "path": "/wallet/transactions",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  }
]
