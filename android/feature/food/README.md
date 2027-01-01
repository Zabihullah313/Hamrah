# Customer food browsing

`FoodRoute()` remains callable from the starter navigation. The active customer navigation calls the overload with its verified, current `Session`; on logout or an account switch it updates or removes that route. Bind the shared authenticated Retrofit client to `@FoodTransport`, with the `/api/v1/` base URL and the JSON converter for `Envelope`. No local bearer token or bypass is provided.

The restaurant card opens details from the listing (`name`, `isOpen`, `menuVersion`) and a paged menu. The existing contract has no customer endpoint for fetching restaurant details by ID. A restaurant search result can supply its full details to `FoodDestination`; a food search result can open a menu by `restaurantId` with a generic heading.

Paging uses one-based, 20-item pages. Each menu collection pins the version of its first page. A newer append retires the whole collection and starts again from page one; older responses return a retryable UI error and do not replace current data. The highest observed version survives refreshes and navigation between menus within the same customer route. When validated connectivity returns, the visible menu is fetched again. The known version floor is cleared with the customer session.

The optional `onAddToCart` callback carries the customer, food, restaurant, price, and menu version. It is only emitted for available foods on the active version. Final navigation must recheck the active customer and apply the cart's availability, price, and restaurant-switch rules. The callback does not persist cart data.

The starter public HTTP routes still return 501. The shared authenticated API, device checks in Persian/English and light/dark, and real-account navigation/cart acceptance remain pending.
