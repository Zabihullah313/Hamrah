import type { Restaurant } from '../dto/restaurant.ts'

/** The small part of a PostgreSQL pool/client needed by these repositories (e.g. node-postgres). */
export interface SqlExecutor {
  query<Row>(sql: string, values?: unknown[]): Promise<{ rows: Row[] }>
}

export interface SqlConnection extends SqlExecutor {
  release(discard?: boolean): void
}

export interface SqlPool extends SqlExecutor {
  connect(): Promise<SqlConnection>
}

export type RestaurantRow = { id: string, name: string, is_open: boolean, menu_version: string | number }

export function toRestaurant(row: RestaurantRow): Restaurant {
  return { id: row.id, name: row.name, isOpen: row.is_open, menuVersion: Number(row.menu_version) }
}

export async function inTransaction<T>(pool: SqlPool, work: (client: SqlConnection) => Promise<T>): Promise<T> {
  const client = await pool.connect()
  let discard = false
  try {
    await client.query('BEGIN ISOLATION LEVEL READ COMMITTED')
    const result = await work(client)
    await client.query('COMMIT')
    return result
  } catch (error) {
    try {
      await client.query('ROLLBACK')
    } catch {
      discard = true
    }
    throw error
  } finally {
    client.release(discard)
  }
}
