export type Role = 'CUSTOMER' | 'DRIVER' | 'RESTAURANT' | 'COURIER'
export type Principal = { userId: string, role: Role }
export type Route = { method: string, path: string, roles: Role[] | null }
