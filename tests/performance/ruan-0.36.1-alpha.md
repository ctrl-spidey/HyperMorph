# HyperMorph lock screen notification stack on ruan

Tested on 28 December 2026. The signed 0.36.1-alpha APK (version code 98) and the installed APK had the same SHA-256 digest, `c48014eefeb9e10cfb62794f2174547fe8fa152d1a126de2adbce2ee0cfe8414`. System UI restarted to load the build and kept the same process ID throughout the final checks.

## Results

Across three runs per build, the 95th percentile of frame time in the System UI notification window fell from **36–38 ms** on 0.36.0-alpha to **16–22 ms** on the final build. The median of the three run medians went from 27 ms to 12 ms. The slowest final run still had a GPU p95 of 14 ms, above the 11 ms baseline.

All percentiles below are in milliseconds. Frames and the two jank columns are counts from the window summary. The trial used the new motion and rendering code before the final changes to hidden touch targets and native list scrolling. Only the final rows correspond to the APK digest above.

| Build | Run | Frames | p50 | p90 | p95 | p99 | GPU p95 | Legacy jank | Jank |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 0.36.0-alpha | 1 | 498 | 25 | 34 | 36 | 48 | 11 | 464 | 0 |
| 0.36.0-alpha | 2 | 486 | 27 | 34 | 36 | 42 | 11 | 454 | 0 |
| 0.36.0-alpha | 3 | 508 | 27 | 36 | 38 | 40 | 11 | 472 | 0 |
| Trial | 1 | 418 | 9 | 13 | 14 | 16 | 7 | 102 | 0 |
| Trial | 2 | 488 | 11 | 16 | 17 | 18 | 9 | 258 | 0 |
| Trial | 3 | 432 | 8 | 13 | 15 | 19 | 6 | 124 | 0 |
| 0.36.1-alpha final | 1 | 564 | 11 | 15 | 16 | 22 | 8 | 294 | 0 |
| 0.36.1-alpha final | 2 | 480 | 12 | 19 | 22 | 25 | 9 | 344 | 0 |
| 0.36.1-alpha final | 3 | 476 | 15 | 21 | 22 | 24 | 14 | 384 | 0 |

## Method

The tablet ran in landscape at 2560 × 1600 and 320 dpi with animator duration scale 1×. The immersive clock, media player and testing indicator were visible. HyperMorph's **Test on lock screen** action sent temporary grouped notifications. System UI showed two top-level cards.

1. Turn the screen off for 800 ms, wake it and wait 1,250 ms.
2. Run `dumpsys gfxinfo com.android.systemui reset`.
3. Use Android input swipes at x = 1260 px. Move up from y = 1140 to 920 to expand, down from 1060 to 1250 to restack, down from 1140 to 1330 for the count, then up from 1238 to 1010 to restore the stack. Each swipe takes 178 ms. Wait 580 ms after each swipe.
4. Read the `NotificationShade` window summary from `dumpsys gfxinfo com.android.systemui framestats`.

The window includes clock, media and other System UI work. Process age, background load and media content varied across builds. Each rolling frame trace retained 120 samples at a reported interval near 8.33 ms. Display presentation timestamps were zero and Android's two jank counters disagreed in every run. These short samples cannot establish delivered FPS, touch latency, a cause for each difference, or a guarantee of smoothness on other devices.

## Interaction checks

- A short, slow upward drag of 52 px over 360 ms returned to the stack. A faster 85 px flick over 65 ms opened the list. Tapping the folded stack also opened it.
- A downward swipe restacked the list. A second swipe revealed the count. Tapping beside the count left it in place. Swiping up restored the stack.
- The folded rear card showed a narrow edge without a cut-off line of text. The count stayed legible on the light wallpaper. The clock resized and the media player stayed in place.
- The temporary samples were cleared. The active HyperMorph sample count was zero after cleanup.

All 15 JVM test programs passed with assertions enabled. [StackMotionTest](../StackMotionTest.java) covers release velocity, direction changes, interrupted animation, cancellation, simulated 30–144 Hz timing and geometry for 1–12 rows. Portrait, longer scrolling lists, multi-touch and horizontal dismissal remain unverified on hardware.
