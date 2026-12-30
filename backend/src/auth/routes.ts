import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "POST",
    "path": "/auth/otp/request",
    "roles": null
  },
  {
    "method": "POST",
    "path": "/auth/otp/verify",
    "roles": null
  },
  {
    "method": "POST",
    "path": "/auth/refresh",
    "roles": null
  },
  {
    "method": "POST",
    "path": "/auth/logout",
    "roles": [
      "CUSTOMER",
      "DRIVER",
      "RESTAURANT",
      "COURIER"
    ]
  }
]
