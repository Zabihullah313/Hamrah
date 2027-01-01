# Restaurant, food and search backend

`postgresCatalog(pool)` in `service/postgres-catalog.ts` constructs the three protected services from a PostgreSQL pool. It does not read environment variables or open a pool at import time. The pool belongs to the shared server; supply its connection settings and credentials via environment variables. No dependency or lockfile change is required to run the test-double suite.

## Integrating the existing routes

Connect these methods only after the shared server has verified the Bearer token and obtained a `Principal`. Pass that principal separately from the body, path parameters, and query. Never derive the principal from a request field or a preview header.

| Existing route under `/api/v1` | Service call after authentication |
| --- | --- |
| `GET /restaurants` | `restaurants.list(principal, query)` |
| `GET /restaurants/me` | `restaurants.getOwned(principal)` |
| `PATCH /restaurants/me` | `restaurants.updateOwned(principal, body)` |
| `GET /restaurants/:id/menu` | `restaurants.menu(principal, id, query)` |
| `POST /restaurants/me/foods` | `foods.create(principal, ifMatch, body)` |
| `PATCH /restaurants/me/foods/:id` | `foods.edit(principal, id, ifMatch, body)` |
| `DELETE /restaurants/me/foods/:id` | `foods.delete(principal, id, ifMatch)` |
| `GET /search` | `search.search(principal, query)` |

Pass parsed JSON and a `URLSearchParams` instance that preserves duplicate query inputs. The shared router should match `/me` as a literal, enforce request size and content type, and serialize each service's `status` and `body` with the JSON envelope headers. The current HTTP stubs still return 501 and their tests remain in place. After wiring, replace those assertions with authenticated HTTP tests, including missing/invalid credentials, customer writes, and cross-owner writes.

## Data and consistency

- Apply the restaurants migration before the foods migration, after the shared users migration is agreed. No users table or key is defined on this branch. `owner_user_id` is a unique UUID resolved from the principal; add the foreign key in a follow-up migration after confirming the users schema and checking existing owner UUIDs. The food-to-restaurant foreign key is already enforced.
- `/restaurants/me` addresses one provisioned restaurant per owner. Provision restaurant rows through the agreed administrative workflow; the API has no public restaurant-creation route. Profile name and status edits leave the menu version unchanged.
- Food writes lock the owning restaurant row and compare the quoted `If-Match` with the stored version. Each successful write increments it in the same transaction. A stale write returns `409 MENU_VERSION_CONFLICT` with the current version; clients must reload before resubmitting. The SQL uses bound parameters, and updates/deletes are scoped to the owner's restaurant.
- A menu response reads both its page and version in a single PostgreSQL statement. Separate HTTP pages may observe different versions; clients must discard stale pages or restart paging rather than combine versions. Listing, menu and search use `name` then `id` ordering, querying one extra row for `hasNext`. Search treats the query as literal text. Closed restaurants and unavailable foods remain visible with their status flags; no order eligibility is inferred.
- Prices are nonnegative safe integers in tomans. PostgreSQL also enforces the range with `BIGINT` constraints.

## Verification

Run `npm.cmd ci` and `npm.cmd test` from `backend` with Node.js 24 or later for the independent service and HTTP boundary tests. PostgreSQL integration is opt-in; a default run reports the skipped database suite.

Use an isolated PostgreSQL test database. The project Compose service describes PostgreSQL 16 as one way to provision it; the checkpoint was tested with PostgreSQL 18.4. The test role needs `CONNECT` and permission to create a schema in that test database. Set `PGHOST`, `PGPORT`, `PGUSER`, `PGPASSWORD`, and `PGDATABASE` in the test shell using local credentials. No testing or production credentials belong in the repository.

The test can discover `pg` without modifying the shared package manifest or lockfile. For example, on Windows PowerShell, from `backend`:

```powershell
$scratch = Join-Path ([System.IO.Path]::GetTempPath()) "hamrah-catalog-driver"
npm.cmd install --prefix $scratch --no-audit --no-fund --ignore-scripts pg@8.23.1
$env:NODE_PATH = Join-Path $scratch "node_modules"
$env:HAMRAH_TEST_POSTGRES = "1"
npm.cmd test
```

The suite creates a randomly named schema, applies both migrations, seeds two owners and uses one customer principal, then removes only its own schema. No test principal is sent through the public HTTP server. The HTTP boundary test sends only untrusted caller fields and verifies they do not activate catalog writes.

The team acceptance checklist still requires the real account and API integration, the owner and customer flows on the shared APK, and the separate Android search history, reconnect and cart integration checks.
