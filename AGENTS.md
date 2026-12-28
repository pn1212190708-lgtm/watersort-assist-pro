# AGENTS.md — Engineering Rules & Context Hygiene

Read `DESIGN.md` before making any change to this repository.

## Non-Negotiable Rules
1. **Spec-Driven & Eval-First:** Never guess pixel coordinates or thresholds from memory. Measure exact RGB/geometry on the screenshot first, add the screenshot to `tests/fixtures/`, and add an assertion in `tests/vn/watersort/assist/VerifyAll.java`.
2. **Pure-Java Engine Invariant:** `BottleReader`, `WaterSolver`, `TemplateMatcher`, `ScreenActions` (visual paths), and `AdDomains` must remain runnable on desktop JVM in `VerifyAll.java` without Android framework runtime calls.
3. **Small, Scoped Diffs:** Each change targets one specific bug or feature. Do not refactor unrelated files in the same commit.
4. **Never Ship Unverified APKs:** Always build via `KEYSTORE_PATH=/home/antigravity/watersort_work/release.keystore ./build.sh` so all Golden Dataset tests + latency budgets + `apksigner verify` pass 100%.
5. **Preserve Upgrade Compatibility:** Always sign with the same `release.keystore` (`alias=watersort`) and increment `android:versionCode` and `android:versionName` in `AndroidManifest.xml`.
6. **Ad & IAP Safety:**
   - Never tap `Cài đặt`, `Install`, `Download`, `Google Play`, or paid IAP banners (`$0.99`).
   - Ignore the bottom banner ad strip (`r.top >= h * 0.85f`) when checking fullscreen ad markers.
   - Auto-recover from `com.android.vending` and browser ad redirects instead of stopping the bot.
