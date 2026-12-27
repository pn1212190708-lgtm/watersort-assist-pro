# WaterSort Assist Pro (Sand Sorting Challenge Auto-Player + A-to-Z Skill)

Production-grade Android Accessibility auto-player for **Sand Sorting Challenge** (`puzzle.sand.sort.challenge`), packaged with a complete A-to-Z engineering skill (`skills/android-game-autoplay-pro/SKILL.md`), automated regression test suite (`tests/`), one-command build script (`build.sh`), and GitHub Actions CI (`.github/workflows/build.yml`).

## Key Capabilities (v4.0)
- **Native Game Binding**: Auto-shows/hides floating bar for `puzzle.sand.sort.challenge`, direct 1-tap launcher, and debounced foreground tracking across all 18 Ad SDKs in the game.
- **Full Obstacle Support**: Standard 4-slot `Bottle`, taller `BottleLong` (5–8 slots), corked full bottles (`medH`-anchored slot math), `?` mystery layers, burlap sacks (`CoveredBottle`), locked `+` bottles (resilient to tutorial hand overlap), and `blockedMoves` anti-stuck recovery.
- **Smart Automation**: Auto-taps `Claim 20` on `Well Done!`, `OpenChestPopup` rewards, and corner `×` / `Skip` on ads while strictly avoiding `Unlock`, `x2`, `Watch`, and `Install` buttons.
- **3 Speed Modes + Diagnostics**: `Thông minh` (default, 1.75s settle on bottle completion), `Siêu nhanh`, `Chắc chắn`, plus 1-tap **"Sao chép nhật ký lỗi"** diagnostic log export.

## Build & Verify Locally
```bash
./build.sh
```
