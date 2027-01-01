import type { Food, FoodInput, FoodPatch } from '../dto/food.ts'

export type FoodChange =
  | { kind: 'create', fields: FoodInput }
  | { kind: 'edit', id: string, fields: FoodPatch }
  | { kind: 'delete', id: string }

export interface FoodRepository {
  /** Ownership, version checking and the write are atomic; no restaurant id is accepted from the caller. */
  change(ownerId: string, expectedVersion: number, change: FoodChange):
    Promise<{ data: Food | { deletedId: string }, version: number }>
}
