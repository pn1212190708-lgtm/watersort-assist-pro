# Feature Spec: WaterSort Assist Pro (Sand Sorting Challenge)

## User Stories & Acceptance Scenarios
- **US-1 (Full-Board Auto-Solve):** Given any live board of `puzzle.sand.sort.challenge` (4..8-slot bottles, `?` mystery layers, corked full bottles, burlap sacks, locked `+` ad bottles, yellow selected highlight), the bot reads every valid bottle with 0 ghost bottles and executes Target-Box-First A* moves until the level clears.
- **US-2 (Popup Automation):**
  - On `Well Done!`, tap purple-gold `Claim 20` (ZNCC ≥ 0.75).
  - On `OpenChestPopup`, tap white `Claim` text centered below `Claim x2` (never tap `Claim x2`).
  - On `Get / Unlock new empty bottle`, wait out grey `Free Ns` countdown, then tap green `Free` (ZNCC ≥ 0.78), strictly ignoring `$0.99` Starter Pack below and bottom banner ads (`y >= 85%`).
- **US-3 (Ad Handling & Play Store Recovery):**
  - On fullscreen video/end-card ads, never tap `Cài đặt` / `Install`; wait for corner `×` (ZNCC ≥ 0.78 or corner X geometry) and tap it.
  - On automatic redirects to `com.android.vending` or mobile browsers, do NOT stop the bot: press `BACK` once (850ms) and relaunch `puzzle.sand.sort.challenge` immediately on retry 2.
- **US-4 (1-Tap Debug Capture):** Tapping `LƯU` on the floating overlay saves a lossless PNG directly to `Pictures/WaterSortDebug/` for Golden Dataset regression testing.

## Edge Cases (Verified in Golden Dataset)
- Vertically touching bottles (Level 12): split at horizontal neck-pinch valley in `0.90..1.08 × medH`.
- Horizontally touching locked `+` bottle & burlap sack near another bottle above (Level 13): split strictly by connected component ID (`compId[p] == cid`) so pixels from unrelated bottles above never leak into the split bounding box.
- Bottom banner ad (`Shopee Cài đặt` at `y > 90%`): excluded from fullscreen ad marker detection.

## Success Criteria
- 100% pass rate on all Golden Dataset fixtures (`VerifyAll.java`).
- Warm engine latency `< 20ms/frame` on desktop JVM, `< 120ms/frame` on mid-range Android.
