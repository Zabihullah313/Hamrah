import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "PUT",
    "path": "/devices/:id",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  },
  {
    "method": "DELETE",
    "path": "/devices/:id",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  }
]
