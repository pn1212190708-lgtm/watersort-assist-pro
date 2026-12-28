# DESIGN.md — WaterSort Assist Pro (v6.1)

## 1. Scope & Boundaries
- **Target game:** `puzzle.sand.sort.challenge` (Sand Sorting Challenge, Unity).
- **Method:** Non-root Android Accessibility Service (`takeScreenshot` + `dispatchGesture`) + optional local DNS-only `VpnService` AdBlocker.
- **Strictly forbidden:** No memory injection (`ptrace`/`il2cpp` hooks), no root privileges, no clicking ad install CTAs (`Cài đặt` / `Install` / `Google Play`) or paid IAP banners (`0,99 US$`).

## 2. Three-Layer Architecture
Strict separation of concerns via clean data contracts:

1. **Capture Layer ([`BotService.java`](src/vn/watersort/assist/BotService.java)):**
   - Captures `HardwareBuffer` screenshots via `AccessibilityService.takeScreenshot()`, reuses a single `int[] pixelBuf` to prevent GC churn.
   - Manages foreground package detection, Play Store / browser ad-redirect recovery (`GLOBAL_ACTION_BACK` → `GAME_PKG` relaunch), and 64-point frame-diff hashing.
2. **Engine Layer (Pure Java — 100% testable on desktop JVM without Android runtime):**
   - [`BottleReader.java`](src/vn/watersort/assist/BottleReader.java): Background estimation, horizontal & vertical valley splitting, `medH`-anchored cork-invariant 4..8-slot sampling, `?` mystery layer (`MYSTERY_COLOR=15`), burlap sack & locked `+` exclusion, top target-box color mask.
   - [`WaterSolver.java`](src/vn/watersort/assist/WaterSolver.java): 2-tier Target-Box-First weighted A* solver with 64-bit packed bottle keys and `blockedMoves` anti-stuck set.
   - [`TemplateMatcher.java`](src/vn/watersort/assist/TemplateMatcher.java): OpenCV-equivalent color ZNCC (`TM_CCOEFF_NORMED`) coarse-to-fine template matcher with automatic resolution scaling (`assets/templates/*.bin`).
   - [`ScreenActions.java`](src/vn/watersort/assist/ScreenActions.java): Visual & Accessibility target pipeline (ZNCC templates first, geometric fallback second, bottom-banner-safe `hasFullscreenAdMarkers`).
   - [`AdDomains.java`](src/vn/watersort/assist/AdDomains.java): Pure-Java DNS query parser, 18-SDK ad blocklist, and IPv4/UDP `NXDOMAIN` packet builder.
3. **Overlay & Control UI Layer ([`MainActivity.java`](src/vn/watersort/assist/MainActivity.java), [`BotService.java`](src/vn/watersort/assist/BotService.java), [`AdBlockVpnService.java`](src/vn/watersort/assist/AdBlockVpnService.java)):**
   - Lightweight draggable floating bar (`CHƠI / DỪNG`, `QUÉT`, `×`, live status + ZNCC % + latency ms).
   - Debug Snapshot capture (`Pictures/WaterSortDebug/`) saving raw lossless PNG + diagnostic ring log for the Golden Dataset.

## 3. Latency & Quality Budgets
| Stage | Target Budget (720×1600) | Hard Ceiling |
|---|---|---|
| `BottleReader.read()` | < 25 ms | 60 ms |
| `WaterSolver.solve()` | < 40 ms | 100 ms |
| `TemplateMatcher.match()` (all templates) | < 15 ms | 40 ms |
| **Total Engine Frame Time** | **< 80 ms** | **150 ms** |

## 4. Golden Dataset & Release Gate
- Every bug fix or new screen **MUST** add its raw screenshot to `tests/fixtures/` and an explicit assertion to [`VerifyAll.java`](tests/vn/watersort/assist/VerifyAll.java).
- `./build.sh` runs `VerifyAll` (accuracy + latency budget) as a mandatory gate before `d8` / `zipalign` / `apksigner`.
- All release APKs must be signed with the persistent release keystore so users can upgrade in-place without uninstalling.
