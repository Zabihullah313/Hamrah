import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "GET",
    "path": "/me",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  },
  {
    "method": "PATCH",
    "path": "/me",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  }
]
