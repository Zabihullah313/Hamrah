import type { Food } from '../dto/food.ts'

export type FoodRow = {
  id: string, restaurant_id: string, name: string, price_toman: string | number, is_available: boolean,
}

export function toFood(row: FoodRow): Food {
  return {
    id: row.id,
    restaurantId: row.restaurant_id,
    name: row.name,
    priceToman: Number(row.price_toman),
    isAvailable: row.is_available,
  }
}
