# Monetization

## Tiers

| | FREE | PREMIUM |
|---|---|---|
| Cat profiles | `MAX_CAT_PROFILES` = 1 | unlimited |
| Cloud AI refinements / 30 days | `CLOUD_RESPONSES_PER_MONTH` = 25 | unlimited (still needs your key) |
| Sound-library categories unlocked | `SOUND_LIBRARY_UNLOCKED_CATEGORIES` = 3 of 8 | all 8 |
| Saved history turns | `MAX_SAVED_HISTORY_TURNS` = 200 | unlimited |

Limits live in **one place** — `FreeTierLimits` in `core/model` — and are enforced
in `domain`/`data`, not in the UI. A screen may *explain* a limit; it must not be
the thing that implements it.

## Products

| Product ID | Type | Notes |
|---|---|---|
| `cattalk_premium_monthly` | subscription | base plan + offer token from Play |
| `cattalk_premium_lifetime` | one-time | acknowledged, never consumed |

Create both in Play Console ▸ Monetize ▸ Products before testing. The IDs are
constants in `BillingRepositoryImpl`.

## How a purchase flows

1. `SubscriptionViewModel.loadProducts()` → `queryProducts()`.
   Play returns real, localised prices; the UI shows **those**, never hardcoded
   prices.
2. User taps Buy → `purchase(productId)`.
3. `BillingRepositoryImpl.launchPurchase` opens the Play sheet via the Activity
   obtained from `ActivityProvider`. If no activity is available (e.g. the app was
   backgrounded), the outcome is `Failed("Open the app again…")` — it never fakes
   success.
4. `onPurchasesUpdated` validates:
   - `responseCode == OK`,
   - at least one purchase in `PURCHASED` state,
   - **acknowledgement succeeds**.
   Only then does the tier become PREMIUM and only then is `Success` returned.
5. `refreshFromPlay()` re-queries Play on every connection (`queryPurchasesAsync`
   for both `SUBS` and `INAPP`) so a reinstall, refund or expiry is reflected the
   next time the app connects. The persisted tier is never trusted on its own —
   it is a cache for offline display, overwritten by Play whenever Play answers.

### Deliberate non-features

- No "restore" that just flips a local flag.
- No purchase state set from a deep link or a debug menu.
- No client-side price constants.
- No retry loop that re-reports an old purchase as new.

## Testing

1. Add your account to **Licence testing** in Play Console.
2. Install an **internal testing** build (sideloaded debug APKs cannot complete
   real purchases — Billing returns `BILLING_UNAVAILABLE`, which the UI reports
   honestly).
3. Buy, then verify: tier flips, `subscriptionTier` persists, restart keeps it.
4. Refund in the Play Console, reopen the app → tier returns to FREE.
5. Cancel → remains PREMIUM until expiry, then FREE.

## Before you ship: server-side verification

Client-side acknowledgement is enough to unlock the UI, but a modified client can
lie to itself. For real revenue protection:

1. Enable **Pub/Sub** notifications for real-time developer notifications.
2. Add a small backend that calls
   `purchases.subscriptionsv2.get` / `purchases.products.get` with a service
   account, and records entitlements keyed by the Play account.
3. Have the app fetch its entitlement from your backend (fall back to the local
   Play query when offline).
4. Verify `packageName`, `productId`, `purchaseState`, and the **obligation to
   acknowledge within 3 days**.

The integration point is `SubscriptionRepository`: implement it against your
backend and swap the Hilt binding in `DataModule`. No UI change is required.

## Free-tier enforcement

`FreeTierLimits` exposes the caps; `CatProfileRepositoryImpl` throws
`ProfileLimitReached` (typed, in `domain`) when a free account exceeds them. The
subscription screen reads the same constants, so the promise and the enforcement
cannot drift.

The cloud quota is the one limit that involves a clock, so it has its own pure
helper: **`CloudUsage`** in `core:model`.

| Function | Meaning |
|---|---|
| `isWindowExpired(settings, now)` | 30 days have elapsed since `usagePeriodStart` |
| `usedInCurrentWindow(settings, now)` | the counter, or `0` if the window is over |
| `isExhausted(settings, isPremium, now)` | premium is never exhausted; free stops at 25 |
| `recordUsage(settings, now)` | +1, or start a new window at 1 |

Rules that follow from this design:

- **No scheduled job is required.** A window rolls over the next time a reading
  happens, so a phone that is switched off for a month is not left "used up".
- **Only real requests are charged.** `AnalyzeCatAudioUseCase` returns
  `cloudUsageCharged = true` only when the request left the device
  (`Success`, `Rejected`, `RateLimited`, `Failure`, `InvalidPayload`). `NotConfigured`
  and `Offline` are free.
- **The cap is enforced in the use case, not the screen**, so conversation mode and
  single-shot interpretation obey the same limit.
- **The user is told.** Exhausting the quota sets `CatTalkError.RateLimited`; the
  reading still happens on-device, but the owner is not silently downgraded.

## Pricing guidance

Not shipped in code (prices are `BillingProduct.price` from Play). If you want a
starting point: ₹99/month and ₹1,999 lifetime for the Indian market are typical
for utility apps of this size; adjust for your store listings and A/B test the
paywall copy rather than the price first.
