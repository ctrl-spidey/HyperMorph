# HyperMorph 0.36.0-alpha on ruan

On 28 December 2026 I tested version code 97 on Xiaomi Home 4.50.0.1209-1118-08120040. The signed local APK and the installed APK both had SHA-256 `16da370be976ddf0217668b7cd4ba83994229f9ecbe8d3eca384001ce9cc0c91`.

## Scope

In the supplied HyperOS 4 launcher I found theme resolution in `ThemeIconLoader.getStyledIcon`, mask handling in `IconComposer.applyStyle` and a separate monochrome path in `_MonochromeIconWidgetState._composeAndCache` with `IconCacheV2`. I could not identify an official standalone set of dark app icons in the archive. This build uses the installed Java launcher's own layered drawables and a HyperMorph colour treatment. An exact visual match against a running HyperOS 4 device remains unverified.

- On compatible builds, Home retains the component, badge, mask and native foreground when only the backdrop changes. Static foreground corrections happen at icon load. A small sample guides the choice between the layered path, a flat bitmap fallback and preserving original artwork.
- The live Calendar uses the existing mask paint for the final tint. The launcher still supplies its date and weekday. On this ROM, tinting only the child drawable left the date unreadable.
- HyperMorph limits the derived bitmap cache to 8 MiB and shares one spare pixel buffer between conversions. Home owns additional graphics outside that budget. Cache clearing follows Home invalidation, configuration changes affecting icon appearance and Android memory pressure. Ordinary app switches can reuse the icons.
- Widget stacks are greyed out, absent from search and disabled in both launcher hook paths. Saved group data stays in place. Resizable folders remain available.

## Device checks

I checked the Home screen, the dock, the drawer, a closed folder preview and the open Google folder. The final build showed the coloured Maps marker without a white square, readable Calculator symbols, the Camera lens, Gallery petals and a live clock face. Calendar displayed Monday 28 in blue and light text. No clock or date settings were changed. I did not test a midnight rollover, work profiles, a third-party icon pack or sustained low-memory conditions on the device.

Dark icons and live icons were enabled at the end. The portrait launcher geometry digest before and after testing was `b9aaa042871909bb4d12823a79a0904545fa266b97f7662b598f26fa486bec2f`. It covers item IDs, containers, screens, coordinates, spans and item types ordered by ID. Earlier landscape checks used a separate digest. No launcher database writes were made by the test commands.

## Matched frame samples

I used the same final APK in portrait at 1600 × 2560, with the same refresh settings, no third-party pack and the testing indicator present. I restarted Home for each condition and ran a warm-up cycle. Each of two measured runs per condition began with an Android `dumpsys gfxinfo com.miui.home reset`. Each run repeated the following cycle three times.

1. Swipe from (1320, 1300) to (300, 1300) over 320 ms and wait 550 ms.
2. Swipe back over 320 ms and wait 550 ms.
3. Swipe from (817, 2130) to (817, 590) over 280 ms and wait 700 ms.
4. Send Back and wait 800 ms.

| Dark icons | Run | Frames | Android janky frames | Median | p90 | p95 | p99 |
|---|---:|---:|---:|---:|---:|---:|---:|
| On | 1 | 1,982 | 5 | 13 ms | 21 ms | 22 ms | 29 ms |
| On | 2 | 1,938 | 4 | 13 ms | 20 ms | 21 ms | 25 ms |
| Off | 1 | 1,896 | 3 | 13 ms | 21 ms | 24 ms | 30 ms |
| Off | 2 | 1,880 | 4 | 13 ms | 21 ms | 24 ms | 28 ms |

The median stayed at 13 ms. Android flagged 9 of 3,920 frames with dark icons on (0.23%) and 7 of 3,776 frames with them off (0.19%). The enabled runs had a lower p95 and a slightly higher jank share. The small sample, run order, animated widgets and other device activity limit attribution. These launcher-wide frame times do not measure sustained display FPS, cold loads or touch latency.

## Local regression checks

All 14 JVM test programs directly under `tests/` passed with assertions enabled. The dark layer cases include profile-independent pixel operations, foreground alpha, camera lens preservation, coloured text, white inset backgrounds, low-contrast glyphs and buffer reuse. The existing Java compiler warning about varargs in `WindowAnim.java` remains.
