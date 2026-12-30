import { createServer } from 'node:http'
import { randomUUID } from 'node:crypto'
import { routes as auth } from './auth/routes.ts'
import { routes as users } from './users/routes.ts'
import { routes as restaurants } from './restaurants/routes.ts'
import { routes as foods } from './foods/routes.ts'
import { routes as search } from './search/routes.ts'
import { routes as wallets } from './wallets/routes.ts'
import { routes as transactions } from './transactions/routes.ts'
import { routes as notifications } from './notifications/routes.ts'

export const routes = [auth, users, restaurants, foods, search, wallets, transactions, notifications].flat()
export function makeServer() {
  return createServer((req,res) => {
    const path = (req.url ?? '').split('?')[0]
    const meta = {requestId: randomUUID(), serverTime: new Date().toISOString(), version: null}
    function reply(status: number, data: unknown, code: string | null) {
      res.writeHead(status, {'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store'})
      res.end(JSON.stringify({data, error: code ? {code, retryable:false} : null, meta}))
    }
    if (path === '/api/v1/health' && req.method === 'GET') return reply(200,{status:'ok'},null)
    const parts = path.split('/')
    const known = routes.some(r => {
      const pattern = ('/api/v1'+r.path).split('/')
      return r.method === req.method && pattern.length === parts.length &&
        pattern.every((s,i) => s.startsWith(':') ? !!parts[i] : s === parts[i])
    })
    // No business operation may run until authentication and ownership checks exist.
    if (known) return reply(501,null,'NOT_IMPLEMENTED')
    return reply(404,null,'NOT_FOUND')
  })
}
