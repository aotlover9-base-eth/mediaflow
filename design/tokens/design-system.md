---
name: "MediaFlow — Material 3 Expressive"
description: "Playful, colorful Material 3 Expressive design system for MediaFlow, a video-first Android phone media player with light, dark, and pure-black AMOLED modes across Cobalt & Mint, Lagoon, and Berry presets."
---

## Overview

MediaFlow is a video-first Android media player and image viewer built on **Material 3 Expressive** (Material You). The interface feels calm, tactile, and joyful without visual clutter: cool neutral-tinted surfaces let video thumbnails and photography breathe, while each screen gets one memorable expressive moment—a soft color band, a playful empty-state shape, or the player's glowing seek bar.

## Colors

MediaFlow uses Material 3 semantic color roles rather than fixed colors. Every surface, container, and accent adapts cleanly between **Light**, **Dark**, and **AMOLED Pure Black (`#000000`)** modes, and supports three user-selectable palette presets: **Cobalt & Mint** (default: indigo, mint teal, violet), **Lagoon** (teal, blue, mint), and **Berry** (magenta, violet, peach).

Surface hierarchy uses five tonal container levels (`surface-container-lowest` through `surface-container-highest`, levels 1 to 5) instead of heavy drop shadows or harsh borders.

```yaml
colors:
  amoled-surface: "#000000"
  amoled-surface-container: "#0E0E10"
  amoled-surface-container-high: "#18181B"

  # Cobalt & Mint Preset (Default) — Light & Dark Semantic Roles
  light:
    primary: "#5B5A8B"
    on-primary: "#FBF7FF"
    primary-container: "#BBB9F1"
    on-primary-container: "#363564"
    secondary: "#006B62"
    on-secondary: "#E2FFF9"
    secondary-container: "#89F5E7"
    on-secondary-container: "#005C54"
    tertiary: "#8720DE"
    on-tertiary: "#FFF6FF"
    tertiary-container: "#A347FB"
    on-tertiary-container: "#000000"
    error: "#A8364B"
    on-error: "#FFF7F7"
    error-container: "#F97386"
    on-error-container: "#6E0523"
    surface: "#FCF8FE"
    on-surface: "#32313B"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#F6F2FA"
    surface-container: "#F0ECF6"
    surface-container-high: "#EAE6F1"
    surface-container-highest: "#E4E1ED"
    surface-variant: "#E4E1ED"
    on-surface-variant: "#5F5E68"
    outline: "#7B7984"
    outline-variant: "#B3B0BC"
    inverse-surface: "#0E0E12"
    inverse-on-surface: "#9E9CA2"
  dark:
    primary: "#C5C2EE"
    on-primary: "#3D3C61"
    primary-container: "#504F74"
    on-primary-container: "#E3E0FF"
    secondary: "#6BD8CB"
    on-secondary: "#004942"
    secondary-container: "#00443D"
    on-secondary-container: "#63D1C3"
    tertiary: "#C081FF"
    on-tertiary: "#32005B"
    tertiary-container: "#A347FB"
    on-tertiary-container: "#000000"
    error: "#F97386"
    on-error: "#490013"
    error-container: "#871C34"
    on-error-container: "#FF97A3"
    surface: "#0E0E12"
    on-surface: "#E7E4F0"
    surface-container-lowest: "#000000"
    surface-container-low: "#131318"
    surface-container: "#191920"
    surface-container-high: "#1F1F26"
    surface-container-highest: "#25252E"
    surface-variant: "#25252E"
    on-surface-variant: "#ACA9B5"
    outline: "#76747F"
    outline-variant: "#484750"
    inverse-surface: "#FCF8FE"
    inverse-on-surface: "#56545A"

  # Lagoon Preset (Teal, Blue, Mint)
  lagoon-light-primary: "#006575"
  lagoon-light-on-primary: "#DCF7FF"
  lagoon-light-primary-container: "#00DCFD"
  lagoon-light-on-primary-container: "#004955"
  lagoon-light-secondary: "#0050D4"
  lagoon-light-on-secondary: "#F1F2FF"
  lagoon-light-secondary-container: "#C4D0FF"
  lagoon-light-on-secondary-container: "#003EA9"
  lagoon-light-tertiary: "#006947"
  lagoon-light-on-tertiary: "#C8FFE0"
  lagoon-light-tertiary-container: "#69F6B8"
  lagoon-light-on-tertiary-container: "#005A3C"
  lagoon-light-surface: "#ECF8FF"
  lagoon-light-on-surface: "#003342"
  lagoon-light-surface-container-lowest: "#FFFFFF"
  lagoon-light-surface-container-low: "#DEF4FF"
  lagoon-light-surface-container: "#C9EEFF"
  lagoon-light-surface-container-high: "#B9EAFF"
  lagoon-light-surface-container-highest: "#AAE6FF"
  lagoon-light-on-surface-variant: "#2F6274"
  lagoon-light-outline: "#4D7D91"
  lagoon-dark-primary: "#7AE6FF"
  lagoon-dark-on-primary: "#005360"
  lagoon-dark-primary-container: "#00DCFD"
  lagoon-dark-on-primary-container: "#004955"
  lagoon-dark-secondary: "#7799FF"
  lagoon-dark-on-secondary: "#001B55"
  lagoon-dark-tertiary: "#9BFFCE"
  lagoon-dark-on-tertiary: "#006443"
  lagoon-dark-surface: "#001017"
  lagoon-dark-on-surface: "#C1ECFF"
  lagoon-dark-surface-container-lowest: "#000000"
  lagoon-dark-surface-container-low: "#00161E"
  lagoon-dark-surface-container: "#001D26"
  lagoon-dark-surface-container-high: "#00232E"
  lagoon-dark-surface-container-highest: "#002A36"
  lagoon-dark-on-surface-variant: "#81B2C7"
  lagoon-dark-outline: "#4B7C8F"

  # Berry Preset (Magenta, Violet, Peach)
  berry-light-primary: "#A31D8E"
  berry-light-on-primary: "#FFEEF6"
  berry-light-primary-container: "#FE70DE"
  berry-light-on-primary-container: "#4F0044"
  berry-light-secondary: "#8329C8"
  berry-light-on-secondary: "#FCEEFF"
  berry-light-secondary-container: "#E7C5FF"
  berry-light-on-secondary-container: "#6C00B0"
  berry-light-tertiary: "#894C00"
  berry-light-on-tertiary: "#FFF0E6"
  berry-light-tertiary-container: "#FF9724"
  berry-light-on-tertiary-container: "#4C2700"
  berry-light-surface: "#FFF3FB"
  lagoon-berry-on-surface: "#412445"
  berry-light-on-surface: "#412445"
  berry-light-surface-container-lowest: "#FFFFFF"
  berry-light-surface-container-low: "#FFEBFC"
  berry-light-surface-container: "#FFDEFE"
  berry-light-surface-container-high: "#FFD6FF"
  berry-light-surface-container-highest: "#FECDFF"
  berry-light-on-surface-variant: "#715074"
  berry-light-outline: "#8E6B91"
  berry-dark-primary: "#FF80E1"
  berry-dark-on-primary: "#5B004E"
  berry-dark-primary-container: "#F76BD9"
  berry-dark-on-primary-container: "#46003D"
  berry-dark-secondary: "#C57EFF"
  berry-dark-on-secondary: "#340058"
  berry-dark-tertiary: "#FFA854"
  berry-dark-on-tertiary: "#572E00"
  berry-dark-surface: "#1D0322"
  berry-dark-on-surface: "#FFDAFE"
  berry-dark-surface-container-lowest: "#000000"
  berry-dark-surface-container-low: "#24062A"
  berry-dark-surface-container: "#2C0B32"
  berry-dark-surface-container-high: "#34103B"
  berry-dark-surface-container-highest: "#3C1543"
  berry-dark-on-surface-variant: "#C69EC7"
  berry-dark-outline: "#8D6A8F"
```

## Typography

**Nunito** (rounded, friendly sans-serif) carries Display and Headline levels for expressive warmth. **Roboto** carries Title, Body, and Label levels for crisp Android legibility at every size, including up to 200% text scaling. **Space Mono** is used for technical media metadata (codecs, bitrates, timecodes, and file paths).

Icons: Material Symbols Rounded

```yaml
typography:
  display-lg:
    fontFamily: "Nunito"
    fontSize: 44px
    fontWeight: 800
    lineHeight: 52px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Nunito"
    fontSize: 32px
    fontWeight: 800
    lineHeight: 40px
    letterSpacing: -0.25px
  headline-lg:
    fontFamily: "Nunito"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 36px
    letterSpacing: -0.2px
  headline-md:
    fontFamily: "Nunito"
    fontSize: 24px
    fontWeight: 700
    lineHeight: 32px
    letterSpacing: 0px
  headline-sm:
    fontFamily: "Nunito"
    fontSize: 20px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: 0px
  title-lg:
    fontFamily: "Roboto"
    fontSize: 20px
    fontWeight: 500
    lineHeight: 26px
    letterSpacing: 0px
  title-md:
    fontFamily: "Roboto"
    fontSize: 16px
    fontWeight: 500
    lineHeight: 24px
    letterSpacing: 0.1px
  title-sm:
    fontFamily: "Roboto"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0.1px
  body-lg:
    fontFamily: "Roboto"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0.25px
  body-md:
    fontFamily: "Roboto"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0.25px
  body-sm:
    fontFamily: "Roboto"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0.4px
  label-lg:
    fontFamily: "Roboto"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0.1px
  label-md:
    fontFamily: "Roboto"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.5px
  label-sm:
    fontFamily: "Roboto"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.5px
  mono-sm:
    fontFamily: "Space Mono"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Phone-only Android layout adapting fluidly from **360 dp to 430 dp** in portrait and expanding cleanly into two-pane or side-rail layouts in **landscape**. Built on a strict **8 dp (`8px`) grid** with **16 dp (`16px`) screen margins** and **48 dp (`48px`) minimum touch targets** on every interactive control.

```yaml
spacing:
  xs: 4px
  sm: 8px
  md: 16px
  lg: 24px
  xl: 32px
  2xl: 48px
  touch-min: 48px
  screen-margin: 16px
```

## Elevation & Depth

Tonal surface layering (`surface` through `surface-container-highest`) replaces drop shadows. In dark mode and AMOLED pure black, containers step upward subtly in luminance rather than using harsh hairline borders.

## Shapes

Expressive Material 3 geometry: cards use `24px` corners, bottom sheets use `28px` top corners, mini-players use `20px` corners, buttons are full pills (`9999px`), and player transport controls are circles (`9999px`).

```yaml
rounded:
  sm: 8px
  md: 12px
  lg: 16px
  mini-player: 20px
  card: 24px
  sheet: 28px
  full: 9999px
```

## Motion & Micro-interaction

Spring-driven Material 3 Expressive motion: bottom sheets rise with a soft overshoot, thumbnails expand into the player as shared elements, the mini-player expands into the full player on swipe up, player controls fade out after 3 seconds of inactivity, and all non-essential motion collapses when `prefers-reduced-motion` is enabled.

```yaml
motion:
  state-change:
    duration: 120ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  sheet-spring:
    duration: 360ms
    delay: 0ms
    timingFunction: cubic-bezier(0.34, 1.36, 0.64, 1)
  player-fade:
    duration: 250ms
    delay: 0ms
    timingFunction: ease-out
  gesture-flash:
    duration: 150ms
    delay: 0ms
    timingFunction: ease-out
```

## Voice & Content Strategy

- **Tone:** Friendly, direct, and calm. Never apologetic in errors ("Couldn't reach SMB share. Check host IP and Wi-Fi." instead of "Sorry, something went wrong!").
- **Capitalisation:** Sentence case everywhere—never all-caps labels.
- **Formatting:** No middle-dot (`·`) separators (use clean spacing, chips, or line breaks) and no arrow symbols (`→`, `>`) inside button labels.
- **Button labels:** Verb-first and outcome-matched (`Play`, `Save`, `Retry`, `Scan again`, `Add folder`, `Open settings`, `Check for updates`).
- **Thumbnails:** Neutral gradient placeholders only—no movie posters or copyrighted artwork.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **List** → `@components/list.html` — `list-single`, `list-two-line`, `list-leading-icon`, `list-trailing-action`, `list-interactive`, `list-interactive-2`
- **Modal** → `@components/modal.html` — `modal-standard`, `modal-alert`, `modal-drawer`
- **Tabs** → `@components/tabs.html` — `tabs-horizontal`, `tabs-with-icon`
