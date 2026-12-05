---
name: "Scanner Liquid Glass"
description: "Dark iOS-26-inspired liquid glass design system for Scanner, a mobile Android PDF document scanning app."
---

## Overview

Scanner is a calm, precision-crafted mobile Android utility for scanning paper documents into crisp PDFs. The interface adopts a dark, iOS-26-inspired "liquid glass" aesthetic: a deep navy-to-violet atmospheric backdrop with soft, diffused color blobs beneath floating, frosted translucent glass surfaces. Generous spacing, large Inter typography, and a single electric cyan accent keep the experience focused, uncluttered, and ad-free.

## Colors

The palette anchors on deep midnight navy and twilight violet atmospheric surfaces, paired with a single electric cyan accent for primary scan actions, active states, and progress indicators. Floating glass surfaces use a 10% white tint with a 1px white border at 20% opacity and a subtle top-edge specular highlight.

- **Primary / Accent:** Electric cyan (`#00E5FF`) reserved for primary CTAs ("Scan", "Export", "Save"), active filter/segment states, and OCR/apply-all toggles.
- **Atmospheric Backdrop:** Deep navy (`#070B1E`) transitioning to deep violet (`#1E113A`), layered with soft blurred cyan and violet ambient blobs.
- **Glass Surfaces:** Translucent white (`#FFFFFF` at 10% opacity) over `backdrop-blur-2xl`, framed by a 1px `#FFFFFF` border at 20% opacity.

```yaml
colors:
  accent: "#00E5FF"
  on-accent: "#002026"
  primary: "#00E5FF"
  on-primary: "#002026"
  primary-container: "#004F58"
  on-primary-container: "#9CF0FF"
  secondary: "#98D0DA"
  on-secondary: "#00363D"
  secondary-container: "#11505A"
  on-secondary-container: "#B3ECF7"
  error: "#FF897D"
  on-error: "#410002"
  error-container: "#93000A"
  on-error-container: "#FFDAD6"
  navy-deep: "#070B1E"
  indigo-mid: "#121336"
  violet-deep: "#1E113A"
  blob-cyan: "#00BCD2"
  blob-violet: "#5B21B6"
  blob-indigo: "#1E3A8A"
  glass-tint: "#FFFFFF"
  background: "#070B1E"
  on-background: "#F1F5F9"
  surface: "#0B1026"
  surface-container-lowest: "#070B1E"
  surface-container-low: "#121735"
  surface-container: "#181E42"
  surface-container-high: "#222954"
  surface-container-highest: "#2C3566"
  on-surface: "#F1F5F9"
  on-surface-variant: "#A5B4CC"
  outline: "#64748B"
  outline-variant: "#334155"
  scrim: "#040612"
```

## Typography

Scanner uses **Inter** across all roles for clean geometric legibility on mobile screens, with `tabular-nums` for page counts, dates, and file sizes. Large titles anchor each view with generous breathing room.

```yaml
typography:
  display-lg:
    fontFamily: "Inter"
    fontSize: 40px
    fontWeight: 700
    lineHeight: 46px
    letterSpacing: -0.03em
  display-lg-mobile:
    fontFamily: "Inter"
    fontSize: 32px
    fontWeight: 700
    lineHeight: 38px
    letterSpacing: -0.025em
  headline-lg:
    fontFamily: "Inter"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.02em
  headline-md:
    fontFamily: "Inter"
    fontSize: 22px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.015em
  title-lg:
    fontFamily: "Inter"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: -0.01em
  title-md:
    fontFamily: "Inter"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: -0.005em
  body-lg:
    fontFamily: "Inter"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 18px
    letterSpacing: 0.01em
  label-md:
    fontFamily: "Inter"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0.01em
  label-sm:
    fontFamily: "Inter"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 14px
    letterSpacing: 0.02em
```

## Layout & Spacing

Mobile-first 390px viewport using a fluid grid with `20px` horizontal page margins and `16px` grid gutters. Generous vertical breathing room separates the large header, search field, and 2-column document grid. Floating bottom docks and action buttons sit cleanly above the bottom safe area with matching bottom scroll padding on main content.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 16px
  gutter-lg: 24px
  gutter-xl: 32px
  section: 40px
  page-margin: 20px
```

## Elevation & Depth

Depth is achieved through **Liquid Glass** layering rather than opaque cards:
- **Layer 0 (Backdrop):** Deep navy-to-violet linear gradient with soft blurred ambient cyan and violet blobs.
- **Layer 1 (Document Content):** Scanned paper pages are rendered crisp and opaque (`#FFFFFF` paper or realistic document imagery) with subtle ambient drop shadows so document edges remain accurate and legible.
- **Layer 2 (Floating Glass UI):** Top bars, search fields, document card frames, bottom docks, and bottom sheets use `bg-glass-tint/10 backdrop-blur-2xl`, a `1px` `border-glass-tint/20` perimeter, and a subtle inner top-edge highlight (`shadow-[inset_0_1px_0_0_rgba(255,255,255,0.28),0_12px_32px_rgba(0,0,0,0.35)]`).
- **Layer 3 (Primary Floating Action & Dragged Items):** The floating "Scan" pill carries a soft electric cyan ambient glow (`shadow-[0_0_28px_rgba(0,229,255,0.38),inset_0_1px_0_0_rgba(255,255,255,0.35)]`). Dragged page thumbnails in Reorder lift with scale and a deep diffused shadow.

## Shapes

All floating glass containers, top bars, bottom docks, and bottom sheets use generous `24px` (`rounded-lg`) to `28px` (`rounded-xl`) corner radii, while inner thumbnails and segmented controls step down to `16px` (`rounded`) or `12px` (`rounded-sm`).

```yaml
rounded:
  sm: 8px
  DEFAULT: 16px
  md: 20px
  lg: 24px
  xl: 28px
  full: 9999px
```

## Motion & Micro-interaction

Motion feels fluid and tactile. Button presses and filter selections respond immediately, while bottom sheets glide up with a smooth decelerating curve and dragged pages lift with spring-like weight.

```yaml
motion:
  state-change:
    duration: 120ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 280ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 180ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
  drag-lift:
    duration: 200ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0.8, 0.2, 1)
```

## Voice & Content Strategy

Copy is crisp, direct, and utility-first—never promotional or cluttered.
- **Tone:** Quietly confident, precise, effortless.
- **Capitalisation:** Sentence case for titles, labels, and toggles ("Apply to all pages", "Searchable text (OCR)"), with concise 1-word action labels where space is tight ("Scan", "Export", "Save", "Share").
- **Numbers & Dates:** Tabular numerals for page counts (`5 pages`, `2 / 5`), short dates (`Dec 4`, `Nov 29`), and file sizes (`1.8 MB`).

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Searchbar** → `@components/searchbar.html` — `searchbar-standard`, `searchbar-with-suggestions`
- **Toggle** → `@components/toggle.html` — `toggle-standard`, `toggle-label`, `toggle-description`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
