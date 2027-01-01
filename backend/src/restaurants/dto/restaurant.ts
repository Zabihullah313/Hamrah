import { fields, flag, text } from './catalog-input.ts'

export type Restaurant = { id: string, name: string, isOpen: boolean, menuVersion: number }
export type RestaurantPatch = Partial<Pick<Restaurant, 'name' | 'isOpen'>>

export function restaurantPatch(input: unknown): RestaurantPatch {
  const body = fields(input, ['name', 'isOpen'])
  const patch: RestaurantPatch = {}
  if (Object.hasOwn(body, 'name')) patch.name = text(body.name)
  if (Object.hasOwn(body, 'isOpen')) patch.isOpen = flag(body.isOpen)
  return patch
}
