import { makeServer } from './server.ts'
import { existsSync } from 'node:fs'
if (existsSync('.env')) process.loadEnvFile('.env')
const port = Number(process.env.PORT ?? 3000)
const host = process.env.HOST ?? '127.0.0.1'
makeServer().listen(port,host,()=>console.log('Hamrah API',host,port))
