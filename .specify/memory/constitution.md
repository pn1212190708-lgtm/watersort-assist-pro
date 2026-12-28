# WaterSort Assist Pro — Project Constitution (Spec Kit)

## Core Principles
1. **Spec-Driven & Eval-First:** Every bug fix or feature begins in `.specify/specs/` and MUST add a real screenshot fixture to `tests/fixtures/` plus an automated assertion in `tests/vn/watersort/assist/VerifyAll.java`.
2. **Pure-Java Engine Isolation:** Vision (`BottleReader`, `TemplateMatcher`, `ScreenActions`), Solving (`WaterSolver`), and DNS AdBlock (`AdDomains`) MUST run identically on desktop JVM and Android without framework runtime coupling.
3. **Strict Latency Budget:** Total engine frame time (`read + solve + match`) MUST stay under `150ms` (target `< 40ms`) on 720×1600 frames.
4. **Zero-Guess UI Matching:** Prefer OpenCV-equivalent Color ZNCC (`TemplateMatcher`) over brittle RGB thresholds for all buttons and ad close icons.
5. **Ad & Payment Safety:** Never tap `Cài đặt`, `Install`, `Download`, `Google Play`, or paid IAP banners (`0,99 US$`). Ignore bottom banner strips (`y >= 85%`) when detecting fullscreen ads. Always auto-recover from Google Play / browser ad redirects.
6. **Release Integrity:** Never ship an APK unless `./build.sh` passes 100% of Golden Dataset evals and `apksigner verify` with the persistent `release.keystore`.
