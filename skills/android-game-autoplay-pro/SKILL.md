---
name: android-game-autoplay-pro
description: End-to-end engineering workflow for building, testing, and shipping production-grade Android Accessibility auto-player APKs for mobile puzzle games (Water/Sand Sort, Number Match, etc.) with zero regressions.
---

# Android Game Auto-Player Pro (A-to-Z Engineering Playbook)

1. **Game Asset & Manifest Intelligence**: Extract exact package name, all Ad SDK activity prefixes, obstacle types (`BottleLong`, `BottleStatic`, `CoveredBottle`, `LockCrate`, `Rock`, `Secret ?`), and popups directly from the game APK/XAPK.
2. **Deterministic Vision Engine**: Dynamic background estimation, `medH`-anchored 4-slot liquid sampling (cork-invariant), recursive valley-splitting for merged bottles, first-class `?` mystery layer support (`MYSTERY_COLOR = 15`), and perceptual Redmean RGB clustering.
3. **Weighted A* Solver**: 64-bit variable-capacity packed bottles, canonical symmetry hashing, top-box target prioritization, hidden-layer sub-goal completion, and `blockedMoves` anti-stuck recovery.
4. **Closed-Loop Accessibility Execution**: 2-frame stability gate, Unity-reliable 200ms pour spacing, full fly-to-box settle wait (1.75s), debounced foreground tracking, 18-SDK ad auto-close, and 40-entry diagnostic ring buffer.
5. **Mandatory Regression Test Gate**: Run `VerifyAll.java` across all real gameplay/popup fixtures + synthetic `BottleLong` & anti-stuck tests before every APK build (`./build.sh`).
