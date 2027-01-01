# Customer cart

The cart uses the existing domain rules and a feature-local Room database (`hamrah-cart.db`). The database stores `foodId`, quantity, displayed menu fields, the menu version, and the cart revision. The account ID is part of every read and write. Room encloses each read–modify–write in a transaction; the UI only publishes a write after it succeeds. The saved revision lets a restaurant-switch confirmation be checked against the same cart even if Room reloads it between operations. The route clears in-memory state and cancels menu work when it leaves or the active account changes.

The cart keeps unavailable lines visible and excludes them from the total. A menu lookup finds the requested foods through the existing paginated menu endpoint, never combining versions. Foods that have disappeared are marked unavailable only after the lookup has checked the entire remaining menu. Loaded items and menus can be rechecked on entry, on Retry, and after connectivity returns. Additions and increases require a successful live lookup. Offline, saved prices and availability remain visible, and reductions or removals still work. Retry reloads and revalidates; it does not repeat a mutation. Integer totals use checked `Long` arithmetic. Price changes are shown in the cart, and replacing another restaurant’s cart requires confirmation plus a fresh check of the target item.

## Navigation and session handoff

- `CartRoute()` still works from the starter menu. In real navigation, call the overload with the current verified customer `Session`. Remove or update the route immediately on logout or account switch. Offline access requires the shared session layer to supply the verified account identity while the network is unavailable.
- For `FoodRoute`'s `onAddToCart` callback, verify that `FoodCartSelection.customerId` matches the active customer and map it to `CartAddRequest(customerId, restaurantId, foodId, quotedPriceToman = priceToman, minimumMenuVersion = menuVersion)`. A `SearchResult.Food` can open its menu through `FoodRoute`, or supply the same cart request using the active account and the search price as a quote. A search result does not carry a menu version, so leave that field unset. These mappings belong in shared navigation; the features do not depend on each other.
- Pass the request once in `CartRoute(addRequest = ...)` and clear it in `onAddConsumed`. This acknowledges delivery to the cart screen, not a successful database write. Do not restore consumed requests after a process restart. The cart does not trust the callback for its stored price, name, or availability.
- Bind the shared authenticated Retrofit client as `@CartTransport` with the `/api/v1/` base URL and its envelope converter. Live checks depend on the production HTTP menu route and token lifecycle. The feature does not create a session or supply credentials. If the team adopts a shared Room database later, migrate the on-device carts before removing this feature database.

## Verification

Run `.\gradlew.bat testDebugUnitTest :app:assembleDebug` from `android/`, and `.\gradlew.bat :feature:cart:connectedDebugAndroidTest` on a connected emulator for Room recovery and transaction checks.

For local UI verification, install the debug APK and explicitly launch the debug preview with `adb shell am start -n ir.hamrah.teamapp/ir.hamrah.feature.cart.preview.CartPreviewActivity`. It uses simulated menu data and a separate Room file. It is not linked from the app's normal navigation or included in release builds.

The real-account flow from menu/search to cart and back still needs verification on the shared APK. Checkout, food orders, delivery fees, and payment are outside Phase 1.
