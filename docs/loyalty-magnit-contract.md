# Native loyalty: verified public contracts, v3.7.2

This is an independently developed wallet. A route or a public JavaScript asset is not an authorization grant. Never import first-party tokens, browser session cookies, app credentials or dynamic QR/TOTP seeds. No real account mutation was performed.

## Magnit public client release 2026.12.24-11.29 (checked 2027-01-01)

| Operation | Public evidence | Implementation |
|---|---|---|
| GET /webgate/v3/user/balance | Ccj7Mhkw.js Ft export; D_89jQwX4.js directly assigns response as bonuses | Root totalPointBalance; verified decimal, no inferred zero, precision 2 |
| GET /webgate/v2/favorite-categories | Ccj7Mhkw.js / LULS7FVr3.js | categories, acceptedCategories, limit; editable only with approved write permission |
| POST /webgate/v2/fc-opt-in | LULS7FVr3.js | categoryIds array, one-time explicit confirmation, stale state/duplicate/cardinality checks |
| GET /webgate/v3/user/coupons/list | zXLJKSj54.js, C0UnEg7P4.js | coupons[], favoriteId, favorite, expirationDate, title, description; never extract couponCode |
| POST /webgate/v2/user/coupons/favorite | zXLJKSj54.js | favoriteId + favorite; exact-body consent; no automatic retry |
| GET /webgate/promoter-v2/v1/offers | C4saifga4.js, C0KhfpJJ4.js | offers[] id/title; do not fabricate details or status |
| GET /webgate/v4/user/transactions/{id} and /v5/user/transactions | Ccj7Mhkw.js | public route only; history schema still unverified, do not display fabricated data |
| GET /webgate/v2/user/cards | Ccj7Mhkw.js | public route only; static vs rotating scannable code and expiry require approved contract |
| POST offer activation | C4saifga4.js | public client sends empty body plus provider context; not enabled until approved write contract |
| Native OTP | public first-party paths exist; independent mobile client contract not yet granted | NativeAuthGateway remains unconfigured by default; no imitation of first-party client |

Source URLs use https://my.magnit.ru/_nuxt/ followed by the named module. Public unauthenticated GET balance previously returned 401 invalid_grant; this demonstrates authentication is mandatory. Read-only and mutation permissions must be granted by the provider for the independent client. Synthetic fixtures confirm mappings and consent, not actual user account access.

## X5
https://x5id.ru/partners offers partner onboarding. OAuth client registration and access to loyalty card/points/categories/history are distinct requests; no registered app credentials or consumer loyalty access were supplied. No native X5 calls are made until a provider-approved contract exists.

## Integration seam
NativeLoyaltyRegistry.installApprovedGateway binds a registered provider gateway. A NativeAuthGateway returns a provider-specific adapter after real authorization. MagnitNativeAdapter uses only the explicit scopes received from that authorized client. A connected session lives in memory and is cleared by disconnect; real token persistence and refresh must follow the actual provider contract, not guesses.

## Required developer access request
Open-source Android wallet "Море карт", repository https://github.com/ivan-s-2001/SeaCard. Request application client registration, approved native auth grant (or provider-operated authorization where required), redirect/refresh requirements, and explicit consumer read permissions for card code/expiry, balance, categories, offers/coupons and history. Separately request category selection/favorite coupons/offer activation scopes with user confirmation. Request sandbox and test accounts. No purchase/point-spending/payment scopes requested.


## 3.7.3 — additional public payloads
- Magnit card list: 1KjUyuMo4.js maps identifiers[], CJY7D2_h3.js reads identifierNo and id. Decode to masked cards only.
- History: C5AlOIkq3.js confirms page and deviceDate (ISO offset seconds via ClimrAKB.js), monthlyTotals[].transactions[], nextPage; DowENuJF3.js displays header/date/money[].value/bonusChanges[].value. Preserve display values exactly, never guess ruble amounts. Paginate only by observed next page.
- Server-issued checkout value: 1KjUyuMo4.js requests a fresh server OTP and builds the QR payload from identifier and issued OTP. No secret seed is generated, copied, stored or requested. Use only a separate granted CARD capability and explicit user tap. Client displays for at most 60s (official UI uses 5min cache); actual cashier acceptance is NOT verified. Never export a dynamic code to watch/widget or retain offline.
- X5 public home served HTML and manifest 5266055b; _auth.lk.cards._index-Z80Dxo7C.js observes cardsResponse.status/data/cardNo/cardName; CardDetailsPopup-V7gr4sx6.js reads balanceResponse.data.balance; selectedFavoriteCategories-BkXmKbP8.js reads selectedCategoriesResponse.data[D/S].category/countCategory/countFactCategory. NameTc-OP73qTpr.js identifies D=Пятёрочка, S=Перекрёсток. X5's publicly visible QR component uses GET image /qrcode/{cardNo} inside the authorized web session. Do not copy browser session or generate a fake QR from card number; no native auth for separate client has been confirmed. X5 codecs are synthetic-test verified payload readers, not live API.
- User elected not to contact official provider support; developer registration request was not sent. No real account actions performed.
