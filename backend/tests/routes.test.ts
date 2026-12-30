import {test,before,after} from 'node:test'
import assert from 'node:assert/strict'
import {makeServer,routes} from '../src/server.ts'
const server = makeServer()
let base: string
before(async () => {
  await new Promise<void>(resolve => server.listen(0,'127.0.0.1',resolve))
  const addr = server.address()
  assert(addr && typeof addr !== 'string')
  base = 'http://127.0.0.1:'+addr.port+'/api/v1'
})
after(()=>{server.close()})
test('health envelope',async()=>{
  const r = await fetch(base+'/health')
  assert.equal(r.status,200)
  const body = await r.json()
  assert.equal(body.data.status,'ok')
  assert.ok(body.meta.requestId && Date.parse(body.meta.serverTime))
  assert.equal(body.error,null)
})
test('unknown endpoint',async()=>assert.equal((await fetch(base+'/missing')).status,404))
test('unique routes',()=>assert.equal(new Set(routes.map(r=>r.method+r.path)).size,routes.length))
for (const r of routes) test('stub '+r.method+' '+r.path,async()=>{
  const res = await fetch(base+r.path.replace(':id','sample'),{method:r.method})
  assert.equal(res.status,501)
  assert.equal((await res.json()).error.code,'NOT_IMPLEMENTED')
})
