import type { Food } from '../../foods/dto/food.ts'
import type { PageRequest } from '../../restaurants/dto/catalog-input.ts'
import type { Restaurant } from '../../restaurants/dto/restaurant.ts'
import type { SearchType } from '../dto/search.ts'

export interface SearchRepository {
  search(type: SearchType, q: string, page: PageRequest): Promise<(Food | Restaurant)[]>
}
