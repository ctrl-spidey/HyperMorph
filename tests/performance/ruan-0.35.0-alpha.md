# HyperMorph 0.35.0-alpha on ruan

On 27 December 2026 I tested the signed release build on a Xiaomi tablet with Home 4.50.0.1209-1118-08120040. The installed APK and the local file both had SHA-256 `0d3d7eb424354b3fbed32152d43e25305042477813036b587cf52daccd99c3c0`.

## Device checks

- In landscape during development, resized a folder into a strip, verified reflow and restored its size. Added an Android calculator widget via the picker, restarted Home, flipped between cards, removed the temporary widget and checked its ID was no longer bound.
- Tested merging an existing MAML widget with an Android widget. One intermediate iteration fell back to the stock move. Returned the widget to its original cells and verified the page geometry before revising the drop handler.
- On the final build in portrait, merged the two native widgets by dragging, saw the selected member alternate between the two IDs, reordered via long press without losing the top member and extracted the linked widget. The earlier false no-space toast was absent.
- Expanded a folder by diagonal drag, observed an adjacent app move, then shrank it. The final portrait pass started and ended with identical grid preferences and identical launcher item IDs, containers, screens, coordinates, spans and item types. This is a comparison within the final pass. The system used different layouts and folder types across earlier sessions.

## Frame samples

Each sample started with a reset of Android gfxinfo for com.miui.home. I read the aggregate counters after the gesture sequence and a screen capture. These include unrelated launcher rendering and capture load. They do not isolate individual hook costs or establish a sustained refresh rate.

| Portrait sample | Frames | Android janky frames | Median | p95 |
|---|---:|---:|---:|---:|
| Four alternating vertical swipe inputs | 582 | 3 (0.52%) | 13 ms | 22 ms |
| Diagonal resize of a folder to 2×2 | 480 | 2 (0.42%) | 15 ms | 22 ms |

## Remaining limits

The reversible layout leaves ordinary Home database records in place. Linked members keep their original cell reservations for restoration. A projected vacancy is not necessarily available to Home for a new item. Only same-page grouping and reflow are supported. The widget picker allocates its own IDs for new members. Original launcher widgets retain their IDs. The 10-member limit, overlap boundary and layout permutations were exercised on the JVM. No ten-card device stress test, cross-ROM test or recording comparison with a live HyperOS 4 launcher was performed.
