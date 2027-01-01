# Owner menu management

`RestaurantRoute()` remains callable from the starter navigation. The navigation host passes the current verified owner `Session` to `RestaurantRoute(session)`; the no-argument route asks the user to sign in. The screen sends events to a Hilt ViewModel, which exposes a `StateFlow<RestaurantUiState>`. The use case validates names and converts Persian, Arabic-Indic, or ASCII digits to a nonnegative integer number of tomans. The maximum is the API's safe integer limit, `9,007,199,254,740,991`.

The menu reads 20 items per page through Paging 3. Each pager is pinned to one restaurant and one menu version. Pages with a different version cannot contribute items to that list. A newer version retires the old pager; an outdated restaurant refresh cannot replace the current one. Food writes use the quoted `If-Match` header. A conflict reloads the menu and discards the old edit so the owner can review the current data. Retry and network restoration reload reads; they do not replay writes.

## Integration

- Bind the shared authenticated Retrofit client as `@RestaurantTransport` when it is ready. It must use the `/api/v1/` base URL and a JSON converter for the shared `Envelope` and the feature DTOs. Without the binding the normal screen reports service unavailability. The interactive sample repository exists only in the debug Compose preview.
- Keep the route scoped to the active owner session in final navigation. The route clears its state and cancels active work when the account changes or the route exits. Shared authentication must remove or update the route on logout or account change and handle token refresh.
- Implement and verify server-side role and ownership checks and atomic menu-version compare-and-increment for the existing routes. Client checks prevent UI mistakes and do not authorize writes. Confirm that the owner menu endpoint returns unavailable items for management, with stable pagination.
- The team acceptance checklist requires the shared APK and API: run the owner flow with two restaurants, a customer, and over two pages; verify food edits from the customer and the second owner are rejected; and check both languages, layout directions, themes, and reconnect behavior on a device. End-to-end verification also covers the separate customer menu, search and cart integration.
