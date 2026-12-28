# Technical Plan: WaterSort Assist Pro (v6.2)

## Architecture (3 Layers)
1. **Capture Layer (`BotService.java`):** `takeScreenshot()` → reused `int[] pixelBuf` → per-stage nanosecond profiler (`readMs`, `solveMs`, `matchMs`) + MediaStore lossless PNG debug snapshot (`LƯU`).
2. **Pure-Java Engine Layer:**
   - `BottleReader.java`: Component-ID-isolated BFS (`int[] compId`), horizontal valley splitting (strictly within `compId == cid`), vertical neck-pinch splitting (`0.90..1.08 × medH`), overlap deduplication, `medH`-anchored slot sampling.
   - `WaterSolver.java`: 2-tier Target-Box-First weighted A* with 64-bit packed bottle state and `blockedMoves` anti-stuck set.
   - `TemplateMatcher.java`: Resolution-independent Color ZNCC (`TM_CCOEFF_NORMED`) using compact binary templates in `assets/templates/*.bin`.
   - `ScreenActions.java`: ZNCC-first visual pipeline + bottom-banner-safe `hasFullscreenAdMarkers(root, h)` + `isAdRedirectPkg(pkg)`.
   - `AdDomains.java`: DNS query parser + 18-SDK blocklist + IPv4/UDP `NXDOMAIN` builder.
3. **Overlay & Control UI (`MainActivity.java`, `BotService.java`, `AdBlockVpnService.java`):**
   - Floating bar (`CHƠI/DỪNG`, `QUÉT`, `LƯU`, `×`) + MaaFramework v2 resource export (`maa_project/`).
