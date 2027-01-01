import type { Principal } from '../../core/types.ts'
import { pageOf, requireRole } from '../../restaurants/dto/catalog-input.ts'
import { reply } from '../../restaurants/dto/catalog-reply.ts'
import { searchInput } from '../dto/search.ts'
import type { SearchRepository } from '../repository/search-repository.ts'

export class SearchService {
  private readonly repository: SearchRepository

  constructor(repository: SearchRepository) {
    this.repository = repository
  }

  search(principal: Principal | null, query: URLSearchParams) {
    return reply(async () => {
      requireRole(principal, 'CUSTOMER')
      const { type, q, page } = searchInput(query)
      return { data: pageOf(await this.repository.search(type, q, page), page) }
    })
  }
}
