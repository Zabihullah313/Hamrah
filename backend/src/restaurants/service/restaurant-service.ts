import type { Principal } from '../../core/types.ts'
import { pageOf, pagination, requireRole, uuid } from '../dto/catalog-input.ts'
import { reply } from '../dto/catalog-reply.ts'
import { restaurantPatch } from '../dto/restaurant.ts'
import type { RestaurantRepository } from '../repository/restaurant-repository.ts'

export class RestaurantService {
  private readonly repository: RestaurantRepository

  constructor(repository: RestaurantRepository) {
    this.repository = repository
  }

  list(principal: Principal | null, query: URLSearchParams) {
    return reply(async () => {
      requireRole(principal, 'CUSTOMER')
      const page = pagination(query)
      return { data: pageOf(await this.repository.list(page), page) }
    })
  }

  menu(principal: Principal | null, restaurantId: unknown, query: URLSearchParams) {
    return reply(async () => {
      const actor = requireRole(principal, 'CUSTOMER', 'RESTAURANT')
      const page = pagination(query)
      const ownerId = actor.role === 'RESTAURANT' ? actor.userId : undefined
      const { items, version } = await this.repository.menu(uuid(restaurantId), page, ownerId)
      return { data: pageOf(items, page), version }
    })
  }

  getOwned(principal: Principal | null) {
    return reply(async () => {
      const { userId } = requireRole(principal, 'RESTAURANT')
      const data = await this.repository.getOwned(userId)
      return { data, version: data.menuVersion }
    })
  }

  updateOwned(principal: Principal | null, body: unknown) {
    return reply(async () => {
      const { userId } = requireRole(principal, 'RESTAURANT')
      const data = await this.repository.updateOwned(userId, restaurantPatch(body))
      return { data, version: data.menuVersion }
    })
  }
}
