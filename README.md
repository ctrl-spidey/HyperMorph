<div align="center">

# HyperMorph

**Native-feel Lock Screen, OriginOS 7 Workbench Recents & Control Centre customization for HyperOS 3 tablets.**

[![Latest Release](https://img.shields.io/github/v/release/ctrl-spidey/HyperMorph?include_prereleases&style=flat-square&color=5E5CE6&label=Release)](https://github.com/ctrl-spidey/HyperMorph/releases/latest)
[![Platform](https://img.shields.io/badge/Android-13%2B%20(API%2033–36)-34C759?style=flat-square&logo=android&logoColor=white)](https://github.com/ctrl-spidey/HyperMorph)
[![HyperOS](https://img.shields.io/badge/HyperOS-3%20Tablets-3482FF?style=flat-square)](https://github.com/ctrl-spidey/HyperMorph)
[![Framework](https://img.shields.io/badge/LSPosed-API%2082%2B-FF9F0A?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![Telegram](https://img.shields.io/badge/Telegram-@spideyHyperOS-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/spideyHyperOS)

[Download Latest APK](https://github.com/ctrl-spidey/HyperMorph/releases/latest) · [Features](#features) · [Screenshots](#screenshots) · [Compatibility](#compatibility) · [Install](#installation)

</div>

---

## Overview

**HyperMorph** (`dev.spider.hypermorph`) is an LSPosed module crafted specifically for **Xiaomi, Redmi, and POCO tablets** running **HyperOS 3**. It brings a redesigned Miuix master-detail settings app with global search, a rich native-feel Lock Screen & Clock Studio, **OriginOS 7 Workbench** style Recents, and refined Control Centre / Notification Shade effects.

Built-in **GitHub Releases auto-updater** automatically checks for newer versions and shows a Miuix changelog dialog right inside the app whenever a new release is pushed.

---

## Features

### Lock Screen & Clock Studio
- **17 Clock Styles** — `Immersive`, `Spire`, `Margin`, `Flip`, `Roman`, `Duo`, `Ribbon`, `Prose`, `Chrono`, `Arc`, and more
- **28 Verified Fonts** — including tuned variable font weights (`MiType`, `TypeMono`, `MiRound`, `MiSerif`, `MiCond`, `Script`) plus custom TTF/OTF font import
- **7 Clock Finishes** — `Solid`, `Blend`, `Glass`, `Overlap`, `Gradient`, `Frosted`, and specular `Chrome`
- **18 Colour Swatches** with separate hours/minutes colours and outline styles
- **10 AGSL Wallpaper Effects** — including `Vignette`, `Mono` (with depth color-pop), `Warm Film`, `Cool Dusk`, and `Horizon`
- **48 Built-in HyperOS Wallpapers** — browsable by category with auto-detected depth cutouts (`_MASK`) and live preview
- **17 Live Lock Screen Widgets** — real next DeskClock alarm, weather, battery, calendar, steps, network, storage & more with zero extra permissions
- **Interactive 5-Tab Customizer Sheet** (`Clock`, `Font`, `Wallpaper`, `Widgets`, `More`) right inside the HyperOS lock screen editor with undo/redo, live sliders, draggable widgets, signature text, and 8 quick-action shortcuts

### Home & Icons
- **3rd-Party Icon Pack Picker** — runtime loader with `appfilter.xml`, dynamic calendar icons, adaptive `DST_OUT`/`DST_IN` unthemed masking, and cached `ConstantState` drawables
- **Dark App Icons Engine** — automatic adaptive & legacy icon darkening with live Clock/Calendar toggle

### Recents & Workbench
- **OriginOS 7 Workbench** layout for tablet Recents with scrollable side strip, peek deck, spine fan, smooth `3D → 2D` dismiss morphing, and orientation-aware cards

### Control Centre & Notifications
- Refined Control Centre layouts, glass styling, native Original fallback with fast-exits, opening wave motion, and **Restart System UI** shortcut
- Grouped notification stacks, shade motion, smooth spring floating banners, and refined volume bar styling

### Miuix Tablet App & Diagnostics
- Adaptive **master-detail split-pane** layout with automatic light/dark theming and Miuix DayNight dialogs
- Instant global search across all settings
- **Compatibility screen** with live scope status (`System UI`, `System Launcher`, `Lock Screen Editor`), OS notes, and one-tap **Copy report** for bug reports
- **In-app Update Checker** — checks `ctrl-spidey/HyperMorph` GitHub Releases and shows changelogs + direct APK download

### Planned / WIP
- Widget stacking *(currently greyed out as pending)*
- Large folders *(currently greyed out as pending)*

---

## Screenshots

| Lock Screen (Depth Effect) | Quick Clock Editor |
| :---: | :---: |
| ![Lock Screen Depth](docs/screenshots/lock-screen.png) | ![Quick Clock Editor](docs/screenshots/lock-customizer.png) |

| Lock Screen Studio (Dark) | Lock Screen Studio (Light) |
| :---: | :---: |
| ![Lock Screen Studio](docs/screenshots/lock-studio.png) | ![Light Theme](docs/screenshots/lock-light.png) |

| Wallpaper Effects & 48-Wallpaper Gallery | Notification Stack & Media Player |
| :---: | :---: |
| ![Wallpaper Gallery](docs/screenshots/lock-wallpapers.png) | ![Notification Stack and Media](docs/screenshots/lock-notifications-media.png) |

| OriginOS 7 Workbench (Landscape) | OriginOS 7 Workbench (Portrait) |
| :---: | :---: |
| ![Workbench Landscape](docs/screenshots/workbench-landscape.png) | ![Workbench Portrait](docs/screenshots/workbench-portrait.png) |

| Control Centre | Compatibility & Diagnostics |
| :---: | :---: |
| ![Control Centre](docs/screenshots/control-centre.png) | ![Compatibility Screen](docs/screenshots/compat.png) |

---

## Compatibility

| OS Version | Status | Notes |
| :--- | :---: | :--- |
| **HyperOS 3 tablets** | **Tested** | Fully tested on **`ruan` (Redmi Pad Pro / POCO Pad 5G, `OS3.0.306.0`, Android 16)**. Other OS3 tablets with Java `com.miui.home` are expected to work. |
| **HyperOS 2 tablets** | Partial | Untested. Core shade, banners, and basic spring effects may work; Workbench Recents, Control Centre Studio, and AOD editor hooks may differ. |
| **HyperOS 4 (8.x Flutter launcher)** | Limited | Flutter launcher (`hasCode=false`) blocks launcher hooks (Workbench Recents, dock/folders, Genie, stacks). System UI & AOD hooks vary by build. |

**Minimum requirement:** Android 13 (API 33) with Zygisk + LSPosed (or Vector).

---

## Installation

1. Download the latest release-signed APK from [Releases](https://github.com/ctrl-spidey/HyperMorph/releases/latest).
2. Install the APK. *(If upgrading from an older debug-signed alpha, uninstall it first.)*
3. Open **LSPosed / Vector**, enable **HyperMorph**, and select scopes:
   - **System UI** (`com.android.systemui`)
   - **System Launcher** (`com.miui.home`)
   - **Lock Screen Editor** (`com.miui.aod`)
4. Reboot (or restart System UI & System Launcher).
5. Open **HyperMorph** and verify all scopes show active in **Compatibility**.

---

## Updating & Releases

HyperMorph checks [`ctrl-spidey/HyperMorph`](https://github.com/ctrl-spidey/HyperMorph/releases/latest) automatically on launch/resume (throttled to every 30 minutes) and manually via **Diagnostics & Tools → Check for updates**.

Every release published on GitHub with a newer version tag (e.g. `v0.31.3-alpha` or `v0.32.0`) and release notes triggers the in-app update dialog with the changelog and APK download link.

### Building & Releasing Locally

Release signing reads credentials from `~/.android/hypermorph-release.properties` (never committed to git):

```properties
storeFile=/path/to/hypermorph-release.keystore
storePassword=YOUR_PASSWORD
keyAlias=hypermorph
keyPassword=YOUR_PASSWORD
```

---

## Attribution & License

- Glass and motion primitives adapted from **HyperSpring** (olilio3) under the **Apache License 2.0**.
- Licensed under the [Apache License 2.0](LICENSE).

---

<div align="center">

**SPIDEY LABS** — Built for the community.

[Channel: @spideyHyperOS](https://t.me/spideyHyperOS) · [Discussion: @spideyHyperOS_discussion](https://t.me/spideyHyperOS_discussion)

</div>
