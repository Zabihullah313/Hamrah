import { fields, flag, invalid, text } from '../../restaurants/dto/catalog-input.ts'

export type Food = { id: string, restaurantId: string, name: string, priceToman: number, isAvailable: boolean }
export type FoodInput = Pick<Food, 'name' | 'priceToman' | 'isAvailable'>
export type FoodPatch = Partial<FoodInput>

const keys = ['name', 'priceToman', 'isAvailable']

function price(input: unknown): number {
  if (typeof input !== 'number' || !Number.isSafeInteger(input) || input < 0) invalid()
  return input === 0 ? 0 : input
}

export function newFood(input: unknown): FoodInput {
  const body = fields(input, keys)
  return { name: text(body.name), priceToman: price(body.priceToman), isAvailable: flag(body.isAvailable) }
}

export function foodPatch(input: unknown): FoodPatch {
  const body = fields(input, keys)
  const patch: FoodPatch = {}
  if (Object.hasOwn(body, 'name')) patch.name = text(body.name)
  if (Object.hasOwn(body, 'priceToman')) patch.priceToman = price(body.priceToman)
  if (Object.hasOwn(body, 'isAvailable')) patch.isAvailable = flag(body.isAvailable)
  return patch
}
