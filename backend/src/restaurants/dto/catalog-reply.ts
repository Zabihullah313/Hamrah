import { randomUUID } from 'node:crypto'

const statusByError = {
  VALIDATION_ERROR: 400,
  UNAUTHORIZED: 401,
  FORBIDDEN: 403,
  NOT_FOUND: 404,
  MENU_VERSION_CONFLICT: 409,
  INTERNAL_ERROR: 500,
} as const

type ErrorCode = keyof typeof statusByError

export class CatalogError extends Error {
  readonly code: ErrorCode
  readonly version: number | null

  constructor(code: ErrorCode, version: number | null = null) {
    super(code)
    this.code = code
    this.version = version
  }
}

type Metadata = { requestId: string, serverTime: string, version: number | null }

export type CatalogReply<T> =
  | { status: 200 | 201, body: { data: T, error: null, meta: Metadata } }
  | { status: number, body: { data: null, error: { code: ErrorCode, retryable: false }, meta: Metadata } }

export async function reply<T>(
  action: () => Promise<{ data: T, version?: number, status?: 200 | 201 }>,
): Promise<CatalogReply<T>> {
  const requestId = randomUUID()
  try {
    const { data, version = null, status = 200 } = await action()
    return { status, body: { data, error: null, meta: { requestId, serverTime: new Date().toISOString(), version } } }
  } catch (cause) {
    const { code, version } = cause instanceof CatalogError ? cause : new CatalogError('INTERNAL_ERROR')
    return {
      status: statusByError[code],
      body: {
        data: null,
        error: { code, retryable: false },
        meta: { requestId, serverTime: new Date().toISOString(), version },
      },
    }
  }
}
