# DESIGN.md

Design system reference for Kinetic, derived from UX sketches shared during development. It records the implemented visual system and retained future design references.

## UI redesign direction

The `ui-redesign` visual pass treats Kinetic as a precise training tool. Vercel's
product interface is a reference for restraint and hierarchy, not a desktop layout
to reproduce on a phone. Keep mobile navigation, readable workout tables, and
accessible touch targets.

- Prefer sentence-case labels, a consistent typography scale, and medium/semibold
  emphasis. Reserve larger numbers for important metrics; avoid tiny captions,
  widely tracked uppercase labels, and repeated heavy-weight headings.
- Use the active palette's foreground for names and ordinary values. Accent colour
  identifies selection, the main action, and chart emphasis, rather than decorating
  every heading, icon, metric, and card border.
- Separate readable primary and secondary text. Use neutral tonal surfaces and
  quiet boundaries, with consistent gutters and corners across screen families.
  Inputs and notes are softly filled and borderless, including inside dialogs.
- Preserve named/custom palettes, light and AMOLED options, completion and error
  semantics, unit conversion, persistence, and existing workflow behaviour.
- Home has a clear next-workout action; history expansion, pagination, and collapse
  controls follow the visible workout rows rather than preceding the list.
- Data uses one visual family across Overview, Progression, Consistency, and the
  monthly report. Existing analytics remain intact; improve hierarchy and selector
  consistency without inventing metrics. Data tabs are text labels with a short
  accent pill under the selection (no track or full-width underline) and swipe
  between pages; range and metric choices are track-free labels whose selection
  gets a soft accent pill.
- Optional explanations belong behind an info action. Validation, recovery, and
  destructive-action consequences remain direct and visible when needed.

Shared rules from the minimal refresh:

- Text fields use `KineticTextFieldDefaults` (12dp, transparent indicators,
  `surfaceContainerHigh` fill, `surfaceContainerHighest` when focused). Inside a
  Material `AlertDialog`, whose surface is already `surfaceContainerHigh`, use
  `dialogColors()` so the field stays visible.
- Use theme text styles, not raw `fontSize` or bold weights. Exceptions are dense
  numeric controls (set rows, timer wheels) and ghosted previous values.
- Use corner tokens only: 8dp for controls and full-width buttons, 12dp for cards,
  inputs and list rows, 20dp for dialogs. Dialog buttons keep the Material shape.
- The error colour is for errors and destructive actions. Neutral changes, such as
  session duration, use secondary text.
- Settings rows have no decorative icons. Rows with a value or that open something
  show a chevron; destructive rows use error text and no chevron.
- Successful saves that need no follow-up use a snackbar, not an OK dialog.
- A routine holds scheduled days, and each day can attach a workout template.

The historical wireframes below are retained references, not a promise that their
older placeholder sections or all-caps treatments are current app behaviour.

---

## Visual Identity

- **Brand name:** Kinetic (tastefully mentioned in top app bar, not plastered everywhere)
- **Default mode:** Follows system (respects device dark/light setting)
- **Light mode:** Available, toggle in Settings
- **Exercise visuals:** Use bundled, theme-aware muscle illustrations generated with Compose drawing primitives. They must work offline for built-in and custom exercises. Do not depend on paid per-exercise media, remote image services, or assets with unclear redistribution rights.
- **Icon set:** Material Symbols (variable weight, FILL 0 default, FILL 1 for active states)
- **Typeface:** Bundled IBM Plex Sans (regular, medium, semibold), with platform
  glyph fallback and system font scaling. See the [font license](composeApp/src/commonMain/composeResources/files/ibm_plex_sans_license.txt).

---

## Theme System

Named themes provide explicit color palette definitions. There is no accent seed,
light/dark recoloring, or AMOLED transformation. A theme with `background = #000000`
uses a pure black app background. A fully monochrome theme also defines neutral palette,
cursor, and selection colors.

`ThemeStateHolder` observes `UiPreferences.theme`. `KineticTheme` maps the selected
`PaletteTheme` into `MaterialTheme.colorScheme` and provides the same palette to
workout badges, effort indicators, muscle categories, and reports. Screen layouts
and existing Material components consume these roles without theme-specific branches.
Android system bar icons automatically follow the active theme's background luminance.

Settings offers a native Android theme selector with curated presets covering Dark,
Light, and AMOLED options, category filtering, palette swatches, and custom theme
import/editing. Import Theme accepts pasted theme definitions with hex colors,
provides live preview with contrast checks, and saves the theme. Custom definitions
and selections live in preferences JSON and participate in full app backup.
Legacy mode/seed fields remain readable for older backups but do not affect rendering.

### Color mapping

| Ghostty parameter | Kinetic role |
| --- | --- |
| `background`, `foreground` | Exact app background and body text |
| `palette = 4` | Primary actions and chart highlights |
| `palette = 6`, `palette = 5` | Secondary and tertiary roles |
| `palette = 1`, `2`, `3` | Failure/error, completion/PR, warm-up/trophy |
| `selection-background`, `selection-foreground` | Selected Material containers and their content |
| `cursor-color` | Text selection handles |

Surface containers mix background toward foreground at 0%, 3%, 5%, 8%, and 12%
(Oklab). On a pure black background those steps stay near-invisible, so AMOLED themes
mix in sRGB at 0%, 4.5%, 8%, 11.5%, and 14.8% (about #0A0A0A, #121212, #1A1A1A, #222222
for a light-grey foreground); the background itself stays #000000. Either way the
containers do not introduce a separate hue. Material surface tint equals the background.
Text over solid palette colors uses foreground or background when readable, otherwise
neutral black/white ink. Secondary text and outlines derive from foreground/background.
Palette indices are shared across the app through `PaletteSlot`; avoid hardcoded
screen colors. Labels and icons continue to identify workout states independently of color.

Secondary text starts at a 65% foreground mix and increases only as needed to
reach 4.5:1 on the neutral surface hierarchy. Saved foreground/background values
are not changed, including intentionally low-contrast custom palettes. `outline`
and `outlineVariant` are decorative 35% and 14% mixes, not text colours.
Use secondary text opaquely; further alpha reduction removes its contrast guarantee.

Supported imports require background, foreground, and palette entries 0–15, using
six-digit RGB hex with an optional `#`. Blank lines, full-line comments, CRLF, quoted
hex values, and repeated assignments (last wins) are accepted. Cursor and selection
entries are optional with deterministic defaults. Palette entries 16–255 are validated
but not used or exported; non-color terminal settings are ignored. This is color-file
compatibility, not a Ghostty configuration interpreter. Compose text selection retains
its native text rendering and a translucent selection overlay: `cursor-text`
round-trips but has no block-cursor equivalent,
and `selection-foreground` controls selected containers rather than selected text glyphs.

Bundled upstream themes and license notices are in [theme-licenses](composeApp/src/commonMain/composeResources/files/theme-licenses/).

---

## Design Tokens

### Typography Scale

```
Display:      48/40/32sp, 400/400/500w, 56/48/40sp line height
Headline:     28/24/22sp, 500w, 36/32/30sp line height
Title:        20/16/14sp, 600/600/500w, 28/24/20sp line height
Body:         16/14/12sp, 400w, 24/22/18sp line height
Label:        14/12/11sp, 500w, 20/16/16sp line height

Ordinary text uses zero tracking; large display/headline text uses slight negative
tracking. Font scaling is never overridden. Tables use tabular numeric features
where supported rather than switching every metric to monospace.
```

### Spacing Scale

```
unit:  4px    Base unit
xs:    4px
sm:    8px    Tight gaps
md:    16px   Standard padding, card padding
lg:    24px   Section gaps
xl:    40px   Major section spacing
gutter: 16px  Horizontal screen margins (20px on mobile)
```

### Border Radius

```
extraSmall: 4dp
small:      8dp    Controls
medium:     12dp   Cards and inputs
large:      16dp
extraLarge: 20dp   Larger overlays
```

### Elevation / Surfaces

```
Surface cards:   surfaceContainer, borderless or quiet neutral boundary
Nav bar:         surface, selected tonal neutral container
Top app bar:     surface, neutral foreground title/actions
Buttons:         main action accented, secondary actions tonal or text
```

---

## Component Catalog

### Navigation Components

| Component | Description |
|-----------|-------------|
| `KineticTopAppBar` | Neutral title and actions, accessible Back target, minimum height 56dp. |
| `KineticBottomNavBar` | Four mobile destinations (Home, Workout, Data, Settings), sentence-case labels, tonal active indicator and filled active icon. |
| `ActiveWorkoutMiniBar` | Collapsed bar above bottom nav when workout is active. Shows current exercise + timer. Tap to reopen workout screen. |

### Layout Components

| Component | Description |
|-----------|-------------|
| `KineticScaffold` | Scaffold with TopAppBar + BottomNavBar + content area |
| `SectionHeader` | Sentence-case titleSmall text + optional secondary action on the right. |
| `KineticCard` | Borderless surfaceContainer background with the shared medium (12dp) shape; content owns its padding. |
| `SupersetFrame` | Links a superset's exercises with a 3dp primary bar in the start gutter, continuous across the list spacing, and a small primary "Superset" label above the first item. |
| `KineticFAB` | 56dp circle, primaryContainer, white icon, bottom-right positioned, elevation shadow. |

### Data Display

| Component | Description |
|-----------|-------------|
| `StatCard` | Label (overline) + value (headline-lg in primary) + unit (label-sm). |
| `StatisticsWidget` | Row of 3 StatCards (workouts, volume, streak). |
| `WorkoutHistoryCard` | Card: icon circle + workout name + date (overline) + 3 stats (duration, volume, sets) + set type chips. |
| `ProfileCard` | Avatar circle (initials) + display name + badges (Level, Streak) under it. |
| `Badge` | surfaceContainerHigh background, icon + label-bold text, rounded-full. |
| `SetTypeBadge` | Borderless W/D/F/number/PR typography tinted by set type inside a 48dp touch target. Tappable to pick set type or remove set. |
| `PersonalRecordList` | One surfaceContainer card of record rows (Home recent records, workout recap): tinted trophy tile, exercise and record type left, set and record metric right, inset dividers. |
| Set input hint | The value logged when an empty field is checked off. Weight and reps are accented independently when the hint and its **Prev** value both exist and differ. |
| `MuscleGroupBarChart` | Horizontal bar chart showing volume per muscle group over a time range. Bars sorted descending by volume. Time range selector (week/month/3 months) via dropdown. Data sourced from session history + exercise muscle group mappings. |

### Input Components

| Component | Description |
|-----------|-------------|
| `SetRow` | Full-bleed grid row: borderless set badge (left), previous, weight, reps, RPE/RIR, borderless check button (right). Weight, reps and RPE/RIR share one column width with 36dp tonal pills (`surfaceContainer`, `surfaceContainerHighest` when focused) centered inside 48dp touch targets and 14sp tabular text; completed rows get a faint full-bleed green tint and transparent input backgrounds. |
| `AddSetButton` | Full-width subtle `surfaceContainer` tonal button: + icon + "Add set" label. |
| `NoteField` / `InputContainer` | `KineticTextFieldDefaults`: `surfaceContainerHigh` fill (`surfaceContainerHighest` focused or in dialogs), 12dp corners, no outline, transparent indicators. |
| `SettingsRow` | Label (left), optional secondary value and chevron (right). No icon. Dimmed when disabled. |
| `ToggleRow` | Label (left), Material 3 Switch (right). |
| Theme selection | Named palettes, optional light/dark selections, and editable Ghostty color definitions. |

### Feedback Components

| Component | Description |
|-----------|-------------|
| `EmptyState` | Centered icon + message text. Used when no data exists. |
| `ErrorBanner` | Error container background, error icon + message + optional retry button. |
| `LoadingOverlay` | Semi-transparent surface overlay with circular progress indicator. |

---

## Screen Specifications

### Home Screen

Up next combines the scheduled workout, Start or Resume, and weekly streak progress.
The current-week strip expands inline to the month calendar, where selecting a day
filters history. Past workouts uses compact grouped rows, search and log actions,
and a history footer. Recent records live on Data Overview.

### Workout Tab

A tonal Empty workout action sits next to the title. The routine header switches
routines, opens the editor, and shows timeline progress. Grouped day rows expose
scheduling and start controls, with the next workout highlighted. Templates show
three compact rows by default, a Show all footer, and creation/import and row menus.

### Settings Screen

```
┌──────────────────────────────┐
│ KineticTopAppBar             │ 64dp
│  [Profile Icon] KINETIC [⚡] │
├──────────────────────────────┤
│ USER PROFILE                 │
│ ┌────────────────────────┐   │
│ │ [Avatar] Alex Kinetic  │   │ ProfileCard
│ │  [Lv 14] [🔥 32 days]  │   │
│ └────────────────────────┘   │
│                              │
│ ACCOUNT                      │
│ ┌────────────────────────┐   │
│ │ 👤 Edit Profile      > │   │ SettingsRow
│ │ 💳 Subscription      > │   │
│ │ 🔒 Privacy           > │   │
│ └────────────────────────┘   │
│                              │
│ PREFERENCES                  │
│ ┌────────────────────────┐   │
│ │ 📏 Unit System   Metric>│   │ SettingsRow
│ │ 🎨 Theme                >│   │
│ │ 🔔 Notifications     > │   │
│ └────────────────────────┘   │
│                              │
│ THEME                        │
│ [Tokyo Night][Frappe] ...   │ Named themes
│ [Sunset][Crimson][Rose] ...  │
│ [🌙 Dark Mode Toggle    ]    │ ToggleRow
│                              │
│ SUPPORT                      │
│ ┌────────────────────────┐   │
│ │ ❓ Help Center        > │   │
│ │ 💬 Feedback           > │   │
│ └────────────────────────┘   │
│                              │
│ [      LOGOUT      ]         │ Outlined error button
│                              │
├──────────────────────────────┤
│ Home │ Workout │ Data │ Settings │ BottomNavBar (Settings active)
└──────────────────────────────┘
```

### Active Workout Screen

```
┌──────────────────────────────┐
│ KineticTopAppBar             │ 64dp
│  PLAN NAME        Rest 1:42  │ Title + rest timer (right)
├──────────────────────────────┤
│ Barbell Bench Press  [⇄][+] │ ExerciseSection header
│  Last: felt heavy. leg drive.│  (name, swap icon, add icon,
│                              │   ghosted last session notes)
│  Set  Weight  Reps  RPE  ✓  │  SetTableHeader
│  [W]  [ 40]  [ 15]  [ -] ☐  │  SetRow (warmup)
│  [1]  [ 80]  [ 10]  [ 8] ☐  │  SetRow
│  [F]  [ 80]  [  8]  [10] ☐  │  SetRow (failure, highlighted)
│  [+ Add Set]                 │  AddSetButton
│                              │
│ Incline Dumbbell Flyes [⇄][+]│ ExerciseSection header
│  Last: great stretch         │
│                              │
│  Set  Weight  Reps  RPE  ✓  │  SetTableHeader
│  [1]  [ 18]  [ 12]  [ 8] ☐  │  SetRow
│  [+ Add Set]                 │  AddSetButton
│                              │
│ ┌──────────────────────────┐ │
│ │  ✓  FINISH WORKOUT       │ │ Primary button (full width)
│ └──────────────────────────┘ │
│ ┌──────────┐ ┌──────────┐   │
│ │Add Exerc.│ │ Settings  │   │ Secondary buttons (split)
│ └──────────┘ └──────────┘   │
├──────────────────────────────┤
│ Home │ Workout │ Data │ Settings │ BottomNavBar (Workout active)
└──────────────────────────────┘
│ [ActiveWorkoutMiniBar]       │ Only shown when nav tab != Workout
│  Barbell Bench Press  1:42   │ Compressed bar, tap to reopen
└──────────────────────────────┘
```

Set type flow: tapping the set badge opens a menu of Normal, Warm-up, Drop, and Failure targets. Current type shown as letter badge (W/N/D/F/PR). RPE is optional (shows "-" when empty). The checkbox marks the set complete.

**Previous** shows the latest logged performance for that exercise across all routines and free workouts. Skip sessions where the exercise was not logged and, for a planned workout, deload sessions of that plan. Tap Previous to copy into an unchecked set. History follows the exercise through reordering; Previous and empty hints follow visible set positions after removal. Warm-up rows take warm-up positions and working rows take working positions, so removing a warm-up never moves warm-up guidance onto a working set. Entered values stay with the surviving set.

**Empty inputs** prefer the latest logged set in the current routine, then Previous, then a configured target. This includes duration. Checking a set accepts hints for blank fields only. Focus hides a hint; leaving the field empty restores it. A progression draft overrides the corresponding hints. Apply fills only blank weight and reps on unchecked sets; it never overwrites a manual entry. During deload, reduce eligible working loads once, including fallback loads, rounded to 2.5 kg or 5 lb. An added set with no load of its own uses the set above it, so it is never heavier. Accent only recommended fields (progression load/reps, deload load), even if unchanged. Ordinary history and targets stay muted, even when different from Previous.

---

## Unit System

Storage: always kilograms. Display conversion in UI layer only.

```
METRIC:    display as kg (stored value)
IMPERIAL:  display as lbs (value * 2.20462)

Rounding: nearest 0.5 lb/kg for display
  79.37 kg → 79.5 kg
  174.98 lbs → 175.0 lbs
  30.001 → 30.0
```

The `UserPreferences.weightUnit` field in the domain model drives conversion. Helper functions in `shared`'s `core.display` package (`kgToDisplay`, `displayWeightToKg`, `convertDisplayedWeight`) handle rounding and swapping.

---

## What's NOT in MVP

| Item | Reason |
|------|--------|
| Exercise photos, videos, or background hero images | Generated muscle illustrations provide offline guidance without paid or ambiguously licensed media |
| Real profile photos | Initials circle placeholder only |
| Heart rate (BPM) in stats | Requires device sensor integration |
| Calories burned | Requires HR + MET estimation |
| Distance tracking | Optional for post-MVP |
| Plan weeks/phases (Week 4 of 12) | WorkoutPlan has ordered day slots only |
| Apple Health / Google Fit toggles | Third-party integration |
| Level badges | Level-style gamification deferred; Home already has a weekly streak card |
| Dynamic Color (Material You) | Post-MVP |
| Social features | Not in product direction |
| Google Drive sync | Post-MVP |
