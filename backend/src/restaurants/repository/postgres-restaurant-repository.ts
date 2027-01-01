import { toFood } from '../../foods/repository/food-row.ts'
import type { FoodRow } from '../../foods/repository/food-row.ts'
import type { PageRequest } from '../dto/catalog-input.ts'
import { CatalogError } from '../dto/catalog-reply.ts'
import type { RestaurantPatch } from '../dto/restaurant.ts'
import { toRestaurant } from './postgres.ts'
import type { RestaurantRow, SqlExecutor } from './postgres.ts'
import type { RestaurantRepository } from './restaurant-repository.ts'

type MenuRow = {
  menu_version: string | number,
  permitted: boolean,
  food: FoodRow | null,
}

export class PostgresRestaurantRepository implements RestaurantRepository {
  private readonly db: SqlExecutor

  constructor(db: SqlExecutor) {
    this.db = db
  }

  async list({ size, offset }: PageRequest) {
    const { rows } = await this.db.query<RestaurantRow>(`
      SELECT id, name, is_open, menu_version
      FROM restaurants
      ORDER BY name, id
      LIMIT $1 OFFSET $2
    `, [size + 1, offset])
    return rows.map(toRestaurant)
  }

  async menu(id: string, { size, offset }: PageRequest, requestingOwner?: string) {
    // There is one statement snapshot for the restaurant version and every item in this page.
    const { rows } = await this.db.query<MenuRow>(`
      SELECT r.menu_version, ($2::uuid IS NULL OR r.owner_user_id = $2) AS permitted,
             CASE WHEN f.id IS NOT NULL THEN row_to_json(f) END AS food
      FROM restaurants r
      LEFT JOIN LATERAL (
        SELECT id, restaurant_id, name, price_toman::text, is_available
        FROM foods
        WHERE restaurant_id = r.id AND ($2::uuid IS NULL OR r.owner_user_id = $2)
        ORDER BY name, id
        LIMIT $3 OFFSET $4
      ) f ON true
      WHERE r.id = $1
      ORDER BY f.name, f.id
    `, [id, requestingOwner ?? null, size + 1, offset])
    const first = rows[0]
    if (!first) throw new CatalogError('NOT_FOUND')
    if (!first.permitted) throw new CatalogError('FORBIDDEN')
    return { items: rows.flatMap(row => row.food ? [toFood(row.food)] : []), version: Number(first.menu_version) }
  }

  async getOwned(ownerId: string) {
    const { rows } = await this.db.query<RestaurantRow>(`
      SELECT id, name, is_open, menu_version FROM restaurants WHERE owner_user_id = $1
    `, [ownerId])
    if (!rows[0]) throw new CatalogError('NOT_FOUND')
    return toRestaurant(rows[0])
  }

  async updateOwned(ownerId: string, patch: RestaurantPatch) {
    const { rows } = await this.db.query<RestaurantRow>(`
      UPDATE restaurants
      SET name = COALESCE($2, name), is_open = COALESCE($3, is_open)
      WHERE owner_user_id = $1
      RETURNING id, name, is_open, menu_version
    `, [ownerId, patch.name ?? null, patch.isOpen ?? null])
    if (!rows[0]) throw new CatalogError('NOT_FOUND')
    return toRestaurant(rows[0])
  }
}
