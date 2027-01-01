import type { Principal, Role } from '../../core/types.ts'
import { CatalogError } from './catalog-reply.ts'

const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

export function requireRole(principal: Principal | null, ...roles: Role[]): Principal {
  if (!principal || typeof principal.userId !== 'string' || !uuidPattern.test(principal.userId)) {
    throw new CatalogError('UNAUTHORIZED')
  }
  if (!roles.includes(principal.role)) throw new CatalogError('FORBIDDEN')
  return { userId: principal.userId.toLowerCase(), role: principal.role }
}

export function invalid(): never {
  throw new CatalogError('VALIDATION_ERROR')
}

export function uuid(input: unknown): string {
  if (typeof input !== 'string' || !uuidPattern.test(input)) invalid()
  return input.toLowerCase()
}

export function text(input: unknown): string {
  if (typeof input !== 'string' || !input.isWellFormed() || input.includes('\0')) invalid()
  const trimmed = input.trim()
  if (!trimmed) invalid()
  return trimmed
}

export function flag(input: unknown): boolean {
  if (typeof input !== 'boolean') invalid()
  return input
}

export function fields(input: unknown, allowed: readonly string[]): Record<string, unknown> {
  if (input === null || typeof input !== 'object') invalid()
  const prototype = Object.getPrototypeOf(input)
  if (prototype !== Object.prototype && prototype !== null) invalid()
  const keys = Object.keys(input)
  if (!keys.length || keys.some(key => !allowed.includes(key))) invalid()
  return input as Record<string, unknown>
}

function wholeNumber(input: string): number {
  if (!/^(0|[1-9][0-9]*)$/.test(input)) invalid()
  const result = Number(input)
  if (!Number.isSafeInteger(result)) invalid()
  return result
}

export type PageRequest = { page: number, size: number, offset: number }
export type Page<T> = { items: T[], page: number, size: number, hasNext: boolean }

export function pagination(query: URLSearchParams, additionalKeys: string[] = []): PageRequest {
  const allowed = ['page', 'size', ...additionalKeys]
  for (const key of query.keys()) {
    if (!allowed.includes(key) || query.getAll(key).length > 1) invalid()
  }
  const page = wholeNumber(query.get('page') ?? '1')
  const size = wholeNumber(query.get('size') ?? '20')
  if (page < 1 || size < 1 || size > 50) invalid()
  const offset = (page - 1) * size
  if (!Number.isSafeInteger(offset + size + 1)) invalid()
  return { page, size, offset }
}

export function pageOf<T>(items: T[], { page, size }: PageRequest): Page<T> {
  return { items: items.slice(0, size), page, size, hasNext: items.length > size }
}

export function expectedVersion(input: unknown): number {
  if (typeof input !== 'string') invalid()
  const match = /^"([0-9]+)"$/.exec(input)
  if (!match) invalid()
  return wholeNumber(match[1])
}
