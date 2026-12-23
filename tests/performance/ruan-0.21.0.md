# ColorOS opening wave and layout

Device check on 21 December 2026. HyperOS 3 on ruan, 2560 × 1600 landscape and 1600 × 2560 portrait. Version code 47.

## What changed

HyperMorph uses its existing Apache-licensed HyperSpring port. The launch preset matches the default opening parameters from upstream revision 9b2864849185e82eb8c51a538d3a655845666ba7. The 32 ms app setting maps to upstream stagger 450. Speed, bounce, perspective and finger response are 1. Row drop and background depth are 20. Row blur is zero. Both the notification shade and Control Centre use the opening wave. The layout still uses Xiaomi controls and scrolling.

## Device checks

* The top cards showed Wi-Fi and Bluetooth. Mobile data appeared in the shortcut grid. The Smart Hub and sound control shared a row. The native tile-order preference was compared byte for byte before and after.
* The pencil opened Studio and the gear launched Settings. The tablet retained the two previous saved looks.
* Rotation exposed a Bluetooth animated vector that sometimes stopped on its opening frame. Both orientations showed a complete glyph after switching the card to a static mark.
* The screen recording shows two openings on the device. It was captured before the Bluetooth glyph refinement. The opening animation is unchanged.

## Frame samples during development

The same Home swipe and NotificationShade framestats sampling procedure as 0.20 was used. Studio and the opening wave were on. These measurements include the rotation fix and precede the indicator-only correction.

| Landscape run at 120 Hz | Frames | Median ms | p95 ms | Vsync gaps over 24 ms |
| --- | ---: | ---: | ---: | ---: |
| First after rotation | 67 | 19.5 | 54.1 | 3 |
| Second | 119 | 22.5 | 30.8 | 0 |
| Third | 119 | 21.2 | 30.7 | 0 |

Total frame time is FrameCompleted minus IntendedVsync. These short runs are sensitive to rotation and background activity. They do not establish a sustained frame rate or isolate the cost of any individual effect.

## Final build

The Ring shortcut switched Android's ringer mode from normal to silent and back to normal. Studio previewed Original with the stock Wi-Fi and Mobile data cards. Cancel restored the ColorOS layout, including Bluetooth. The native shortcut order remained unchanged. The seven JVM test groups passed.
