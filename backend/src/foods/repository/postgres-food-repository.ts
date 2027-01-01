import { CatalogError } from '../../restaurants/dto/catalog-reply.ts'
import { inTransaction } from '../../restaurants/repository/postgres.ts'
import type { SqlConnection, SqlPool } from '../../restaurants/repository/postgres.ts'
import { toFood } from './food-row.ts'
import type { FoodRow } from './food-row.ts'
import type { FoodChange, FoodRepository } from './food-repository.ts'

type VersionRow = { menu_version: string | number }

export class PostgresFoodRepository implements FoodRepository {
  private readonly pool: SqlPool

  constructor(pool: SqlPool) {
    this.pool = pool
  }

  change(ownerId: string, expectedVersion: number, change: FoodChange) {
    return inTransaction(this.pool, async client => {
      const { rows: [restaurant] } = await client.query<VersionRow & { id: string }>(`
        SELECT id, menu_version FROM restaurants WHERE owner_user_id = $1 FOR UPDATE
      `, [ownerId])
      if (!restaurant) throw new CatalogError('FORBIDDEN')

      if (change.kind !== 'create') {
        const { rows: [food] } = await client.query<{ restaurant_id: string }>(`
          SELECT restaurant_id FROM foods WHERE id = $1
        `, [change.id])
        if (food && food.restaurant_id !== restaurant.id) throw new CatalogError('FORBIDDEN')
      }

      const currentVersion = Number(restaurant.menu_version)
      if (currentVersion !== expectedVersion) throw new CatalogError('MENU_VERSION_CONFLICT', currentVersion)
      const data = await this.write(client, restaurant.id, change)
      const { rows: [updated] } = await client.query<VersionRow>(`
        UPDATE restaurants
        SET menu_version = menu_version + 1
        WHERE id = $1 AND menu_version < 9007199254740991
        RETURNING menu_version
      `, [restaurant.id])
      if (!updated) throw new CatalogError('INTERNAL_ERROR')
      return { data, version: Number(updated.menu_version) }
    })
  }

  private async write(client: SqlConnection, restaurantId: string, change: FoodChange) {
    if (change.kind === 'delete') {
      const { rows: [removed] } = await client.query<{ id: string }>(`
        DELETE FROM foods WHERE restaurant_id = $1 AND id = $2 RETURNING id
      `, [restaurantId, change.id])
      if (!removed) throw new CatalogError('NOT_FOUND')
      return { deletedId: removed.id }
    }

    if (change.kind === 'create') {
      const { rows: [created] } = await client.query<FoodRow>(`
        INSERT INTO foods (restaurant_id, name, price_toman, is_available)
        VALUES ($1, $2, $3, $4)
        RETURNING id, restaurant_id, name, price_toman, is_available
      `, [restaurantId, change.fields.name, change.fields.priceToman, change.fields.isAvailable])
      return toFood(created)
    }

    const { rows: [updated] } = await client.query<FoodRow>(`
      UPDATE foods
      SET name = COALESCE($3, name), price_toman = COALESCE($4, price_toman), is_available = COALESCE($5, is_available)
      WHERE restaurant_id = $1 AND id = $2
      RETURNING id, restaurant_id, name, price_toman, is_available
    `, [
      restaurantId, change.id, change.fields.name ?? null, change.fields.priceToman ?? null,
      change.fields.isAvailable ?? null,
    ])
    if (!updated) throw new CatalogError('NOT_FOUND')
    return toFood(updated)
  }
}
