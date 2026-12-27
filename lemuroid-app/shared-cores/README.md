# Shared emulators

Save states only load in an emulator that understands their format, so these must not be newer than the
copies on the other devices. They replace Lemuroid's own copies in the app.

| File | Version | From |
| --- | --- | --- |
| mgba | 0.10.5 (26b7884) | built from mgba-emu/mgba with NDK 28 |
| fceumm | 5cd4a43 | built from libretro/libretro-fceumm with NDK 28 |
| gambatte | 5ab5012 | libretro nightly, 2026-12-26 |
| genesis_plus_gx | 5d0164b | libretro nightly, 2026-12-26 |
| mednafen_ngp | a50d5ac | libretro nightly, 2026-12-26 |
| mednafen_supafaust | 642d1d1 | libretro nightly, 2026-12-26 |
| picodrive | | libretro nightly, 2026-12-26 |

The nightly mGBA and FCEUmm write a newer state format that mGBA 0.10.5 and FCEUmm 5cd4a43 refuse.
Before updating any of these, check that a state written by the new one loads on every other device.
