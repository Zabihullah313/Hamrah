import type { Principal } from '../../core/types.ts'
import { expectedVersion, requireRole, uuid } from '../../restaurants/dto/catalog-input.ts'
import { reply } from '../../restaurants/dto/catalog-reply.ts'
import { foodPatch, newFood } from '../dto/food.ts'
import type { FoodRepository } from '../repository/food-repository.ts'

export class FoodService {
  private readonly repository: FoodRepository

  constructor(repository: FoodRepository) {
    this.repository = repository
  }

  create(principal: Principal | null, ifMatch: unknown, body: unknown) {
    return reply(async () => {
      const { userId } = requireRole(principal, 'RESTAURANT')
      const result = await this.repository.change(userId, expectedVersion(ifMatch), { kind: 'create', fields: newFood(body) })
      return { ...result, status: 201 }
    })
  }

  edit(principal: Principal | null, foodId: unknown, ifMatch: unknown, body: unknown) {
    return reply(async () => {
      const { userId } = requireRole(principal, 'RESTAURANT')
      return this.repository.change(userId, expectedVersion(ifMatch), { kind: 'edit', id: uuid(foodId), fields: foodPatch(body) })
    })
  }

  delete(principal: Principal | null, foodId: unknown, ifMatch: unknown) {
    return reply(async () => {
      const { userId } = requireRole(principal, 'RESTAURANT')
      return this.repository.change(userId, expectedVersion(ifMatch), { kind: 'delete', id: uuid(foodId) })
    })
  }
}
