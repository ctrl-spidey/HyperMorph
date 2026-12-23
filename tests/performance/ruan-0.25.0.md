# Control Centre performance on ruan

On 22 December 2026 I sampled five portrait pulls at 120 Hz per build with the same saved layout, System UI shade window and testing badge. Each pull ran from (1460, 1) to (1460, 1390) over 375 ms. Closing used Android's status bar collapse command. The new build had an extra opening for visual inspection after restarting System UI.

Each sample uses at most the first 900 ms of valid gfxinfo frame records. A gap counts consecutive intended vsync timestamps more than 16 ms apart. Elapsed time runs from intended vsync to swap completion. These are diagnostic proxies, not display presentation timestamps or measured FPS. Process age, background load and warm-up can affect the comparison.

|Build|Action|Gaps per run|Total gaps|Median of run medians in ms|Median of run p95 in ms|
|---|---|---|---:|---:|---:|
|0.24.1|CC|[21, 21, 23, 16, 20]|101|24.3|38.9|
|0.24.1|Close|[20, 14, 13, 15, 14]|76|20.0|39.8|
|0.25.0|CC|[19, 11, 6, 8, 6]|50|17.6|40.0|
|0.25.0|Close|[13, 12, 14, 12, 12]|63|19.4|36.5|
