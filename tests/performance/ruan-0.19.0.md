# HyperMorph 0.19.0 wake check on ruan

This is a short on-device check of Android's NotificationShade window. The clock and compact media player cleared each other. When the player expanded in landscape, the clock moved to the left and the widgets moved to the right. The clock also made room for an incoming notification.

## Method

The tablet was in landscape at a reported 8.3 ms frame interval. For each run, the display slept for at least 1.7 seconds. Android gfxinfo frame statistics were collected for com.android.systemui after waking. Each sample includes completed NotificationShade rows from the first new frame through the next 1.1 seconds. Completion time is FrameCompleted minus IntendedVsync. It includes work outside HyperMorph and does not measure actual display presentation or FPS. A gap counts consecutive intended timestamps over 24 ms apart and can include idle time.

| Build | Run | Frames | Median completion (ms) | 95th percentile (ms) | Gaps over 24 ms |
| --- | --- | ---: | ---: | ---: | ---: |
| 0.18.0 | 1 | 42 | 37.4 | 66.9 | 7 |
| 0.18.0 | 2 | 88 | 28.6 | 45.6 | 2 |
| 0.19.0 | 1 | 53 | 40.3 | 55.3 | 7 |
| 0.19.0 | 2 | 87 | 15.3 | 54.9 | 8 |
| 0.19.0 | 3 | 92 | 9.8 | 53.3 | 7 |
| 0.19.0 | 4 | 96 | 20.0 | 48.2 | 5 |

## Interpretation

Run 1 of 0.19.0 followed a System UI restart. The old build was already running. The later runs show lower median times but the slowest frames and gaps vary. In particular, run 2 of 0.18.0 had fewer long gaps than the new runs. There is no consistent performance win established by this sample. Media state, notifications, thermal state, shader caching and power management can all change the results. The build does not guarantee sustained 120 FPS.

The clock reuses recorded drawing commands during a wake, date formatting is cached, and the wallpaper shader is compiled for the chosen effect. Glass widgets sample the wallpaper inside their bounds. The tilt listener is opt-in. Motion and glass widget effects respect the gaming pause. The checks did not measure gaming performance, battery life or physical sensor movement.

For lighter rendering, use Original under Wallpaper effect and disable Tilt wallpaper, Cinematic wake and unlock, or Glass widgets as needed. The responsive layout can stay on independently.
