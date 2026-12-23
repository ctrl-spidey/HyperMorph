# Control Centre Studio verification

21 December 2026 · ruan · HyperOS 3 · HyperMorph 0.20.0 alpha, version code 46

The installed APK matched the local signed APK. SHA-256 is `67bb2594a761d7bb50861f5aba1ac60d83cd0ca5251c7b388e173d7a95307e2b`.

## Frame measurements

Landscape, 2560 × 1600, 120 Hz, Colour wave off and the separate Liquid glass effect off. From Home, swipe from (2280, 1) to (2280, 1380) over 375 ms. Sample the first 1.1 seconds of new NotificationShade frames in System UI gfxinfo framestats. Each row combines three opens. Studio used Pearl with two wide tiles and vertical sliders. Original used the same installed module with Studio disabled.

| Build and mode | Frames | Median ms | p95 ms | FrameCompleted past deadline | Gaps over 24 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Earlier 0.19.1 run | 360 | 13.2 | 29.3 | 0 | 0 |
| 0.20 Studio | 359 | 19.6 | 29.9 | 1 | 0 |
| 0.20 Original | 360 | 19.5 | 29.0 | 3 | 0 |

Total time is FrameCompleted minus IntendedVsync. The GPU pipeline allows work on several frames simultaneously. This duration is distinct from the display interval. Runs varied substantially, and the 0.19.1 sample was taken hours earlier. This short test cannot establish a speedup, uninterrupted 120 fps or performance in games.

## Functional checkpoint

* Long-pressing the date opened an attached editor while unlocked. Original and Studio, live resizing, tint, horizontal and vertical bars, Apply, Cancel and recall of two saved looks were exercised. The app editor also recalled both looks.
* Changing Xiaomi icon labels while leaving Edit caused an out-of-range grid measurement in a preliminary build. The current build confines resizing to the active main panel and checks span bounds before measurement. On the installed build the labels-on, labels-off transitions, rotation and subsequent tests kept one System UI process. With native labels on, shortcut layout and styling revert to Xiaomi.
* A horizontal drag changed actual brightness and volume on the development build. Both values were restored. The final build displayed horizontal sliders and switched between the shade and controls with Colour wave enabled. The original wave preference was restored.
* A temporary silent MediaSession with synthetic album art changed the player tint in the final build. The sample app was uninstalled. Xiaomi supplies the expanded player and transport controls.
* All seven JVM test groups and three on-device Android harnesses passed. No launcher or HyperDeX changes were made.
* Known limits include four-column HyperOS 3 layout assumptions, fixed large-card sizes, two shortcut widths, and one shared native order across saved looks. Additional ROMs and a long gaming session have not been tested.
