import type { Food } from '../../foods/dto/food.ts'
import type { PageRequest } from '../dto/catalog-input.ts'
import type { Restaurant, RestaurantPatch } from '../dto/restaurant.ts'

export interface RestaurantRepository {
  /** List and menu reads fetch up to size + 1 records. The menu carries the version from the same snapshot. */
  list(page: PageRequest): Promise<Restaurant[]>
  menu(id: string, page: PageRequest, requestingOwner?: string): Promise<{ items: Food[], version: number }>
  getOwned(ownerId: string): Promise<Restaurant>
  updateOwned(ownerId: string, patch: RestaurantPatch): Promise<Restaurant>
}
