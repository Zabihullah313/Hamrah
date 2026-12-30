import type { Route } from '../core/types.ts'
export const routes: Route[] = [
  {
    "method": "POST",
    "path": "/restaurants/me/foods",
    "roles": [
      "RESTAURANT"
    ]
  },
  {
    "method": "PATCH",
    "path": "/restaurants/me/foods/:id",
    "roles": [
      "RESTAURANT"
    ]
  },
  {
    "method": "DELETE",
    "path": "/restaurants/me/foods/:id",
    "roles": [
      "RESTAURANT"
    ]
  }
]
