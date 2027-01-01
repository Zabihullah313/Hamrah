import { toFood } from '../../foods/repository/food-row.ts'
import type { FoodRow } from '../../foods/repository/food-row.ts'
import type { PageRequest } from '../../restaurants/dto/catalog-input.ts'
import { toRestaurant } from '../../restaurants/repository/postgres.ts'
import type { RestaurantRow, SqlExecutor } from '../../restaurants/repository/postgres.ts'
import type { SearchType } from '../dto/search.ts'
import type { SearchRepository } from './search-repository.ts'

export class PostgresSearchRepository implements SearchRepository {
  private readonly db: SqlExecutor

  constructor(db: SqlExecutor) {
    this.db = db
  }

  async search(type: SearchType, q: string, { size, offset }: PageRequest) {
    const params = [q, size + 1, offset]
    if (type === 'food') {
      const { rows } = await this.db.query<FoodRow>(`
        SELECT id, restaurant_id, name, price_toman, is_available
        FROM foods
        WHERE strpos(lower(name), lower($1)) > 0
        ORDER BY name, id
        LIMIT $2 OFFSET $3
      `, params)
      return rows.map(toFood)
    }
    const { rows } = await this.db.query<RestaurantRow>(`
      SELECT id, name, is_open, menu_version
      FROM restaurants
      WHERE strpos(lower(name), lower($1)) > 0
      ORDER BY name, id
      LIMIT $2 OFFSET $3
    `, params)
    return rows.map(toRestaurant)
  }
}
