import assert from 'node:assert/strict'
import { test } from 'node:test'
import type { Principal } from '../src/core/types.ts'
import { makeServer, routes } from '../src/server.ts'
import { RestaurantService } from '../src/restaurants/service/restaurant-service.ts'
import { FoodService } from '../src/foods/service/food-service.ts'
import { SearchService } from '../src/search/service/search-service.ts'
import type { RestaurantRepository } from '../src/restaurants/repository/restaurant-repository.ts'
import type { FoodRepository } from '../src/foods/repository/food-repository.ts'
import type { SearchRepository } from '../src/search/repository/search-repository.ts'

const owner: Principal = { userId: '11111111-1111-4111-8111-111111111111', role: 'RESTAURANT' }
const customer: Principal = { userId: '22222222-2222-4222-8222-222222222222', role: 'CUSTOMER' }
const restaurant = { id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa', name: 'Kitchen', isOpen: true, menuVersion: 7 }
const food = {
  id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
  restaurantId: restaurant.id,
  name: 'Soup',
  priceToman: 150_000,
  isAvailable: true,
}
const validFood = { name: food.name, priceToman: food.priceToman, isAvailable: food.isAvailable }

test('catalog route roles match the contract and caller claims do not activate stubbed writes', async t => {
  const catalogRoutes = routes.filter(({ path }) => path.startsWith('/restaurants') || path === '/search')
  assert.deepEqual(catalogRoutes.map(({ method, path, roles }) => [method, path, roles]), [
    ['GET', '/restaurants', ['CUSTOMER']],
    ['GET', '/restaurants/:id/menu', ['CUSTOMER', 'RESTAURANT']],
    ['GET', '/restaurants/me', ['RESTAURANT']],
    ['PATCH', '/restaurants/me', ['RESTAURANT']],
    ['POST', '/restaurants/me/foods', ['RESTAURANT']],
    ['PATCH', '/restaurants/me/foods/:id', ['RESTAURANT']],
    ['DELETE', '/restaurants/me/foods/:id', ['RESTAURANT']],
    ['GET', '/search', ['CUSTOMER']],
  ])
  const server = makeServer()
  await new Promise<void>(resolve => server.listen(0, '127.0.0.1', resolve))
  t.after(() => new Promise<void>((resolve, reject) => server.close(error => error ? reject(error) : resolve())))
  const address = server.address()
  assert(address && typeof address !== 'string')
  for (const { method, path } of catalogRoutes.filter(route => route.method !== 'GET')) {
    const response: Response = await fetch(`http://127.0.0.1:${address.port}/api/v1${path.replace(':id', food.id)}`, {
      method,
      headers: { 'Content-Type': 'application/json', 'If-Match': '"7"', 'X-User-Id': owner.userId, 'X-Role': owner.role },
      body: JSON.stringify({ ...validFood, userId: owner.userId, role: owner.role }),
    })
    assert.equal(response.status, 501)
    assert.match(response.headers.get('content-type') ?? '', /^application\/json/)
    const body = await response.json()
    assert.equal(body.data, null)
    assert.deepEqual(body.error, { code: 'NOT_IMPLEMENTED', retryable: false })
    assert.equal(body.meta.version, null)
  }
})

test('food writes require an authenticated restaurant role before accessing storage', async () => {
  const foods = new FoodService({
    change: async () => assert.fail('unauthorized request reached the repository'),
  })
  const replies = await Promise.all([
    foods.create(null, '"7"', validFood),
    foods.create(customer, '"7"', validFood),
    foods.edit(customer, food.id, '"7"', { priceToman: 1 }),
    foods.delete(customer, food.id, '"7"'),
    foods.create({ ...owner, userId: 'not-a-uuid' }, '"7"', validFood),
  ])
  assert.deepEqual(replies.map(reply => [reply.status, reply.body.error?.code]), [
    [401, 'UNAUTHORIZED'], [403, 'FORBIDDEN'], [403, 'FORBIDDEN'], [403, 'FORBIDDEN'], [401, 'UNAUTHORIZED'],
  ])
})

test('rejects invalid food bodies, ids and If-Match without reaching storage', async () => {
  const foods = new FoodService({
    change: async () => assert.fail('invalid input reached the repository'),
  })
  for (const priceToman of [-1, 1.25, '42', 9_007_199_254_740_992, Infinity, null]) {
    assert.equal((await foods.create(owner, '"7"', { ...validFood, priceToman })).body.error?.code, 'VALIDATION_ERROR')
  }
  for (const body of [null, [], {}, { ...validFood, name: '   ' }, { ...validFood, name: 'a\0b' },
    { ...validFood, role: 'RESTAURANT' }, { ...validFood, restaurantId: restaurant.id },
    { ...validFood, isAvailable: 'true' }]) {
    assert.equal((await foods.create(owner, '"7"', body)).status, 400)
  }
  for (const header of [undefined, '7', '*', 'W/"7"', '"7", "8"', '"-1"', '"9007199254740992"']) {
    assert.equal((await foods.create(owner, header, validFood)).status, 400)
  }
  assert.equal((await foods.edit(owner, 'not-a-uuid', '"7"', { priceToman: 2 })).status, 400)
  assert.equal((await foods.edit(owner, food.id, '"7"', {})).status, 400)
  assert.equal((await foods.delete(owner, 'not-a-uuid', '"7"')).status, 400)
})

test('forwards only validated changes and derives the owner id from the principal', async () => {
  const calls: Parameters<FoodRepository['change']>[] = []
  const foods = new FoodService({
    change: async (...args) => {
      calls.push(args)
      const [, version, change] = args
      return { data: change.kind === 'delete' ? { deletedId: food.id } : food, version: version + 1 }
    },
  })
  const created = await foods.create(owner, '"7"', { ...validFood, name: '  Soup  ' })
  assert.equal(created.status, 201)
  assert.deepEqual(created.body.data, food)
  assert.equal(created.body.meta.version, 8)
  assert.match(created.body.meta.requestId, /^[0-9a-f-]{36}$/)
  assert.ok(Number.isFinite(Date.parse(created.body.meta.serverTime)))
  assert.equal(created.body.error, null)
  assert.equal((await foods.edit(owner, food.id.toUpperCase(), '"8"', { isAvailable: false })).status, 200)
  assert.equal((await foods.edit(owner, food.id, '"9"', { priceToman: 0 })).status, 200)
  assert.deepEqual((await foods.delete(owner, food.id, '"10"')).body.data, { deletedId: food.id })
  assert.deepEqual(calls, [
    [owner.userId, 7, { kind: 'create', fields: validFood }],
    [owner.userId, 8, { kind: 'edit', id: food.id, fields: { isAvailable: false } }],
    [owner.userId, 9, { kind: 'edit', id: food.id, fields: { priceToman: 0 } }],
    [owner.userId, 10, { kind: 'delete', id: food.id }],
  ])
})

test('profile operations accept only name/status, and menus pass the requesting owner for access checks', async () => {
  const repository: RestaurantRepository = {
    list: async () => assert.fail('unexpected list'),
    getOwned: async id => {
      assert.equal(id, owner.userId)
      return restaurant
    },
    updateOwned: async (id, patch) => {
      assert.equal(id, owner.userId)
      assert.deepEqual(patch, { name: 'Main Kitchen', isOpen: false })
      return { ...restaurant, ...patch }
    },
    menu: async (id, page, requestingOwner) => {
      assert.equal(id, restaurant.id)
      assert.deepEqual(page, { page: 1, size: 20, offset: 0 })
      assert.equal(requestingOwner, owner.userId)
      return { items: [food], version: 7 }
    },
  }
  const service = new RestaurantService(repository)
  assert.equal((await service.getOwned(customer)).status, 403)
  assert.equal((await service.updateOwned(owner, { ownerUserId: customer.userId })).status, 400)
  assert.equal((await service.updateOwned(owner, { isOpen: 'false' })).status, 400)
  assert.equal((await service.getOwned(owner)).body.meta.version, 7)
  assert.equal((await service.updateOwned(owner, { name: ' Main Kitchen ', isOpen: false })).status, 200)
  assert.equal((await service.menu(owner, 'not-a-uuid', new URLSearchParams())).status, 400)
  const menu = await service.menu(owner, restaurant.id, new URLSearchParams())
  assert.deepEqual(menu.body.data, { items: [food], page: 1, size: 20, hasNext: false })
  assert.equal(menu.body.meta.version, 7)
})

test('customer listing and search enforce query shape and use one extra record for hasNext', async () => {
  const restaurants = new RestaurantService({
    list: async page => {
      assert.deepEqual(page, { page: 2, size: 1, offset: 1 })
      return [restaurant, { ...restaurant, id: food.id }]
    },
    getOwned: async () => assert.fail('unexpected get'),
    updateOwned: async () => assert.fail('unexpected update'),
    menu: async () => assert.fail('unexpected menu'),
  })
  const repository: SearchRepository = {
    search: async (type, q, page) => {
      assert.equal(type, 'food')
      assert.equal(q, 'سوپ')
      assert.deepEqual(page, { page: 2, size: 1, offset: 1 })
      return [food]
    },
  }
  const search = new SearchService(repository)
  for (const query of ['page=0', 'page=1.5', 'page=%2B1', 'page=2&page=3', 'size=51', 'size=', 'unknown=1',
    'page=9007199254740991&size=50', 'page=9007199254740992']) {
    assert.equal((await restaurants.list(customer, new URLSearchParams(query))).status, 400)
  }
  for (const query of ['type=food', 'q=soup', 'q=%20&type=food', 'q=soup&type=other', 'q=q&q=r&type=food',
    'q=soup&type=food&type=restaurant']) {
    assert.equal((await search.search(customer, new URLSearchParams(query))).status, 400)
  }
  assert.equal((await search.search(owner, new URLSearchParams('q=soup&type=food'))).status, 403)
  assert.equal((await restaurants.list(owner, new URLSearchParams())).status, 403)
  const page = await restaurants.list(customer, new URLSearchParams('page=2&size=1'))
  assert.deepEqual(page.body.data, { items: [restaurant], page: 2, size: 1, hasNext: true })
  assert.equal(page.body.meta.version, null)
  const results = await search.search(customer, new URLSearchParams({ q: ' سوپ ', type: 'food', page: '2', size: '1' }))
  assert.deepEqual(results.body.data, { items: [food], page: 2, size: 1, hasNext: false })
})
