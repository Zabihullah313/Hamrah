import { invalid, pagination, text } from '../../restaurants/dto/catalog-input.ts'

export type SearchType = 'food' | 'restaurant'

export function searchInput(query: URLSearchParams) {
  const page = pagination(query, ['q', 'type'])
  const type = query.get('type')
  if (type !== 'food' && type !== 'restaurant') invalid()
  return { type, q: text(query.get('q')), page }
}
