# HyperMorph 0.37.0-alpha on ruan

Test date 28 December 2026. Version code 99. Signed APK SHA-256 `15e19317e522db021d110aa7ff89ea9e043971e56942700d9770deb26439150b`.

## Scope

This is a phone beta. The physical device was a Xiaomi tablet running HyperOS 3. The phone dimensions below were rendered off screen with Android views on that tablet. The tests did not use a phone ROM, a physical under-display fingerprint sensor or an AMOLED always-on panel.

The module hands ambient display back to Xiaomi. It checks display power, interactivity, screen broadcasts and available System UI doze and dream callbacks. While suspended it restores the native clock children, removes its clock and wallpaper effects, cancels media and stack motion, and leaves input to the system. The existing Copy report action includes available callbacks, suspend and resume counts and the last media binding status. It does not include titles or album art.

The music card adapts to the available width and height, system insets and recognized visible fingerprint views. Very narrow cards place the transport controls on a separate row. Short displays use a smaller cover in the expanded view to preserve the clock. The module sends button and seek events to the original System UI views. Missing or incompatible media controls and touch exploration leave the native header in place.

## Checks

- All 16 JVM test programs passed with assertions enabled. [MobileLockTest](../MobileLockTest.java) covers 64 combinations of ambient signals, out-of-order transitions, release and reversal, 9,090 media layout samples and portrait clock clearance.
- [ClockHandoffTest](../android/ClockHandoffTest.java) ran on Android with two synthetic clock containers. Across 12 handoffs and 48 ambient pre-draw calls, hidden children stayed hidden, original opacity returned, vendor opacity changes survived and the custom overlay detached.
- [PlayerDeviceTest](../android/PlayerDeviceTest.java) used System UI resource IDs, Android controls and synthetic media. It exercised all three transport buttons, seek and cancellation, tap and drag, animated interruption, metadata changes, fallback with missing controls, gesture clearance and reset on sleep. No active media session was used by the fixture.
- The portrait check rendered the immersive clock and automatic widget row at 55%, 80% and 120% with the player expanded. The test covers the widget overlap seen on the tablet and the clock disappearing on the shortest portrait preview. It also checks that expanding and collapsing the player preserves the original notification view.

| Viewport in dp | Orientation | Control and layout test |
|---|---|---|
| 320 × 568 | Phone portrait | Passed |
| 360 × 800 | Phone portrait | Passed |
| 800 × 360 | Phone landscape | Passed |
| 800 × 1280 | Tablet portrait | Passed |
| 1280 × 800 | Tablet landscape | Passed |

## On-device follow-up

The signed APK was installed locally. The installed and local digests matched. After the System UI restart, the same process stayed alive across three sleep and wake cycles in portrait at 1600 × 2560. The real compact player appeared below a notification. An upward drag on the cover opened it. The notification disappeared completely, with clear space between the clock, widgets and expanded player. Tapping the cover and swiping down restored the compact player and notification. No live transport controls were pressed and no personal notifications were dismissed.

Phone-specific AOD pulses, always-on schedules, fingerprint unlocking and vendor media view variants still require validation on a handset. Hardware frame timing and battery impact were not measured. Launcher support remains dependent on the installed launcher.
