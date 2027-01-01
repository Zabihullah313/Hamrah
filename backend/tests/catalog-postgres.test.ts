import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { test } from 'node:test'
import type { Principal } from '../src/core/types.ts'
import type { Food } from '../src/foods/dto/food.ts'
import type { Page } from '../src/restaurants/dto/catalog-input.ts'
import type { CatalogReply } from '../src/restaurants/dto/catalog-reply.ts'
import type { Restaurant } from '../src/restaurants/dto/restaurant.ts'
import type { SqlPool } from '../src/restaurants/repository/postgres.ts'
import { postgresCatalog } from '../src/restaurants/service/postgres-catalog.ts'

const ownerA: Principal = { userId: '11111111-1111-4111-8111-111111111111', role: 'RESTAURANT' }
const ownerB: Principal = { userId: '22222222-2222-4222-8222-222222222222', role: 'RESTAURANT' }
const customer: Principal = { userId: '33333333-3333-4333-8333-333333333333', role: 'CUSTOMER' }
const restaurantA = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
const restaurantB = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
const missingFood = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc'

function success<T>(reply: CatalogReply<T>, status = 200): T {
  assert.equal(reply.status, status, JSON.stringify(reply.body))
  assert.equal(reply.body.error, null)
  assert.ok(reply.body.data !== null)
  return reply.body.data
}

function foodData(reply: CatalogReply<Food | { deletedId: string }>, status = 200): Food {
  const data = success(reply, status)
  assert.ok('id' in data)
  return data
}

function pageQuery(page: number, size = 20) {
  return new URLSearchParams({ page: String(page), size: String(size) })
}

type TestPool = SqlPool & { end(): Promise<void> }

test('catalog services on PostgreSQL', {
  skip: process.env.HAMRAH_TEST_POSTGRES === '1' ? false : 'set HAMRAH_TEST_POSTGRES=1 for a local test database',
}, async t => {
  const { Pool } = createRequire(import.meta.url)('pg') as {
    Pool: new (options?: Record<string, unknown>) => TestPool,
  }
  const schema = `catalog_test_${randomUUID().replaceAll('-', '')}`
  const admin = new Pool({ connectionTimeoutMillis: 5000 })
  const db = new Pool({ options: `-c search_path=${schema}`, connectionTimeoutMillis: 5000 })
  let schemaCreated = false
  t.after(async () => {
    try {
      await db.end()
      if (schemaCreated) await admin.query(`DROP SCHEMA ${schema} CASCADE`)
    } finally {
      await admin.end()
    }
  })
  await admin.query(`CREATE SCHEMA ${schema}`)
  schemaCreated = true
  for (const migration of [
    '../db/migrations/restaurants/20261231205637_restaurants_create.sql',
    '../db/migrations/foods/20261231205638_foods_create.sql',
  ]) {
    await db.query(await readFile(new URL(migration, import.meta.url), 'utf8'))
  }
  await db.query(`
    INSERT INTO restaurants (id, owner_user_id, name) VALUES ($1, $2, 'Kitchen'), ($3, $4, 'Kitchen')
  `, [restaurantB, ownerB.userId, restaurantA, ownerA.userId])
  const { restaurants, foods, search } = postgresCatalog(db)

  await t.test('list ordering and owner profile edits are scoped to the principal', async () => {
    const first = success(await restaurants.list(customer, pageQuery(1, 1)))
    const second = success(await restaurants.list(customer, pageQuery(2, 1)))
    assert.deepEqual(first.items.map(item => item.id), [restaurantA])
    assert.deepEqual(second.items.map(item => item.id), [restaurantB])
    assert.equal(first.hasNext, true)
    assert.equal(second.hasNext, false)
    const after = success(await restaurants.updateOwned(ownerA, { name: 'Main Kitchen', isOpen: true }))
    assert.deepEqual(after, { id: restaurantA, name: 'Main Kitchen', isOpen: true, menuVersion: 0 })
    assert.equal(success(await restaurants.updateOwned(ownerA, { isOpen: false })).isOpen, false)
    assert.equal(success(await restaurants.getOwned(ownerB)).name, 'Kitchen')
    assert.equal((await restaurants.updateOwned(customer, { isOpen: true })).status, 403)
    assert.equal((await restaurants.menu(ownerB, restaurantA, pageQuery(1))).status, 403)
    assert.deepEqual(success(await restaurants.menu(customer, restaurantA, pageQuery(1))).items, [])
    assert.equal((await restaurants.menu(customer, missingFood, pageQuery(1))).status, 404)
  })

  await t.test('price and availability update in the same transaction as the menu version', async () => {
    const created = await foods.create(ownerA, '"0"', { name: 'سوپ', priceToman: 9_007_199_254_740_991, isAvailable: true })
    const item = foodData(created, 201)
    assert.equal(item.restaurantId, restaurantA)
    assert.equal(item.priceToman, 9_007_199_254_740_991)
    assert.equal(created.body.meta.version, 1)

    for (const actor of [customer, ownerB]) {
      const denied = await foods.edit(actor, item.id, '"1"', { priceToman: 1 })
      assert.equal(denied.status, 403)
      assert.equal(denied.body.error?.code, 'FORBIDDEN')
      assert.equal(denied.body.meta.version, null)
      assert.equal((await foods.delete(actor, item.id, '"1"')).status, 403)
    }
    const stale = await foods.edit(ownerA, item.id, '"0"', { priceToman: 1 })
    assert.equal(stale.status, 409)
    assert.deepEqual(stale.body.error, { code: 'MENU_VERSION_CONFLICT', retryable: false })
    assert.equal(stale.body.meta.version, 1)
    assert.equal(success(await restaurants.menu(customer, restaurantA, pageQuery(1))).items[0].priceToman,
      9_007_199_254_740_991)

    const edited = await foods.edit(ownerA, item.id, '"1"', { name: 'سوپ گوجه', priceToman: 0, isAvailable: false })
    assert.deepEqual(foodData(edited), { ...item, name: 'سوپ گوجه', priceToman: 0, isAvailable: false })
    assert.equal(edited.body.meta.version, 2)
    const read = await restaurants.menu(ownerA, restaurantA, pageQuery(1))
    assert.deepEqual(success(read).items, [edited.body.data])
    assert.equal(read.body.meta.version, 2)

    const deleted = await foods.delete(ownerA, item.id, '"2"')
    assert.deepEqual(success(deleted), { deletedId: item.id })
    assert.equal(deleted.body.meta.version, 3)
    assert.equal((await foods.delete(ownerA, item.id, '"2"')).status, 409)
    assert.equal((await foods.delete(ownerA, item.id, '"3"')).status, 404)
    const after = await restaurants.menu(customer, restaurantA, pageQuery(1))
    assert.deepEqual(success(after).items, [])
    assert.equal(after.body.meta.version, 3)
  })

  await t.test('one of two simultaneous writers wins and readers see only committed menu versions', async () => {
    const input = { name: 'Pizza 100%', priceToman: 120_000, isAvailable: true }
    const writes = await Promise.all([foods.create(ownerB, '"0"', input), foods.create(ownerB, '"0"', input)])
    assert.deepEqual(writes.map(result => result.status).sort(), [201, 409])
    assert.ok(writes.every(result => result.body.meta.version === 1))
    const connection = await db.connect()
    try {
      await connection.query('BEGIN')
      await connection.query('UPDATE foods SET price_toman = 333000 WHERE restaurant_id = $1', [restaurantB])
      await connection.query('UPDATE restaurants SET menu_version = 2 WHERE id = $1', [restaurantB])
      const before = await restaurants.menu(customer, restaurantB, pageQuery(1))
      assert.equal(before.body.meta.version, 1)
      assert.equal(success(before).items[0].priceToman, 120_000)
      await connection.query('COMMIT')
    } finally {
      await connection.query('ROLLBACK').finally(() => connection.release())
    }
    const after = await restaurants.menu(customer, restaurantB, pageQuery(1))
    assert.equal(after.body.meta.version, 2)
    assert.equal(success(after).items[0].priceToman, 333_000)
  })

  await t.test('three pages have stable UUID tie-breaking and searches match literal names', async () => {
    const ids: string[] = []
    for (let index = 0; index < 45; index++) {
      const result = await foods.create(ownerA, `"${3 + index}"`, { name: 'سوپ', priceToman: index, isAvailable: true })
      ids.push(foodData(result, 201).id)
    }
    const pages = await Promise.all([1, 2, 3].map(page => restaurants.menu(customer, restaurantA, pageQuery(page))))
    assert.ok(pages.every(response => response.body.meta.version === 48))
    assert.deepEqual(pages.map(response => success(response).hasNext), [true, true, false])
    const ordered = ids.slice().sort()
    assert.deepEqual(pages.flatMap(response => success(response).items.map(item => item.id)), ordered)

    const matches = success(await search.search(customer, new URLSearchParams('type=food&q=سوپ&page=3'))) as Page<Food>
    assert.deepEqual(matches.items.map(item => item.id), ordered.slice(40))
    assert.equal(matches.hasNext, false)
    const literal = success(await search.search(customer, new URLSearchParams({ type: 'food', q: '%' }))) as Page<Food>
    assert.deepEqual(literal.items.map(item => item.name), ['Pizza 100%'])
    const quoted = success(await search.search(customer, new URLSearchParams({ type: 'food', q: "x' OR 1=1 --" })))
    assert.deepEqual(quoted.items, [])
    const restaurantsQuery = new URLSearchParams('type=restaurant&q=KITCHEN&size=1')
    const kitchens = success(await search.search(customer, restaurantsQuery)) as Page<Restaurant>
    assert.equal(kitchens.items[0].name, 'Kitchen')
    assert.equal(kitchens.hasNext, true)
  })

  await t.test('a failed version increment rolls back the food write, and DB constraints reject invalid rows', async () => {
    const max = Number.MAX_SAFE_INTEGER
    await db.query('UPDATE restaurants SET menu_version = $2 WHERE id = $1', [restaurantB, max])
    const saturated = await foods.create(ownerB, `"${max}"`, { name: 'Rolled back', priceToman: 1, isAvailable: true })
    assert.equal(saturated.status, 500)
    assert.equal(saturated.body.error?.code, 'INTERNAL_ERROR')
    const after = await restaurants.menu(customer, restaurantB, pageQuery(1))
    assert.equal(after.body.meta.version, max)
    assert.deepEqual(success(after).items.map(item => item.name), ['Pizza 100%'])
    await assert.rejects(db.query('INSERT INTO foods (restaurant_id, name, price_toman) VALUES ($1, $2, $3)',
      [restaurantB, 'Bad price', -1]), { code: '23514' })
    await assert.rejects(db.query('INSERT INTO foods (restaurant_id, name, price_toman) VALUES ($1, $2, $3)',
      [missingFood, 'Orphan', 0]), { code: '23503' })
  })
})
