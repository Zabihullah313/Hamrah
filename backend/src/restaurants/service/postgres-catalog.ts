import { PostgresFoodRepository } from '../../foods/repository/postgres-food-repository.ts'
import { FoodService } from '../../foods/service/food-service.ts'
import { PostgresSearchRepository } from '../../search/repository/postgres-search-repository.ts'
import { SearchService } from '../../search/service/search-service.ts'
import { PostgresRestaurantRepository } from '../repository/postgres-restaurant-repository.ts'
import type { SqlPool } from '../repository/postgres.ts'
import { RestaurantService } from './restaurant-service.ts'

export function postgresCatalog(pool: SqlPool) {
  return {
    restaurants: new RestaurantService(new PostgresRestaurantRepository(pool)),
    foods: new FoodService(new PostgresFoodRepository(pool)),
    search: new SearchService(new PostgresSearchRepository(pool)),
  }
}
