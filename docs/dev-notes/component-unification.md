# Component unification — one canonical component per role

Rule: one component per UI role, in `feature/ui-common`, variants only for
real behaviour differences (never for looks), all visual values from theme
tokens so the four Telos styles stay uniform. Screens must not rebuild a
role from raw Material primitives. Adoption is measured by
`tools/validation/audit_hardcoded_theme.py` (`raw_*` / `canonical_*`
informational categories); promote a category to GATED with a fresh
baseline once its migration batch lands.

Audit basis: 2027-01-02, main `77fe9de3` (v1.46.574, #352 TV merged; #353 theme open, no file overlap) for canonical files;
bulk counts from the local snapshot (stale, mirrored `app/ui` <-> `feature`
copies deduped feature-preferred), so treat counts as order-of-magnitude
and re-measure in CI before gating.

| Role | Canonical | Raw/local outside ui-common (deduped) | State |
|---|---|---|---|
| Search | `TelosSearchBar` (+ `TelosSearchVariant.InApp/Compact`; launcher `SearchBar` mirrors tokens) | `TelosSearchTopBar` alias, `MediaSearchBar` delegating, `PickerSearchHeader` raw DockedSearchBar, Files local `SearchBar` wrapper | Batch 1: picker + Files migrated, top-bar is alias, launcher aligned |
| Cards | `TelosCard` (in-app; `LauncherCard` wallpaper-facing, `InnerCard` nested) | raw Card/Elevated/Outlined ~60, 37 local `*Card` defs | Batch 2: `TelosCard` added (InnerCard lacks ColumnScope/onClick), 48 raw feature cards migrated |
| Headers/scaffold | `TelosAppScaffold` | TopAppBar ~15, raw Scaffold ~22, 9 local headers | Migrate per feature |
| Tabs/segmented | `TelosConnectedButtonGroup` (expressive controls) | Tab/TabRow/Segmented ~14, 5 local, FilterChip ~202 as de-facto segmented | Name canonical, migrate, audit chip misuse |
| Dialogs/sheets | `TelosDialog` / `TelosBottomSheet` (TelosPopups) | AlertDialog ~215, Dialog ~12, ModalBottomSheet 0 | Batch 2: 214 feature AlertDialog -> TelosDialog (app/ui mirrors + settings/freeze/assistant excluded, 1 positional-arg dialog left) |
| Banners/snackbar | `Banner` / `SmallMessage` | 4 local banners, 6 local SnackbarHosts, no canonical host | Add host to TelosAppScaffold, retire locals |
| Chips | (to name: expressive chip in ui-common; app/ui `Chip.kt` is legacy) | FilterChip ~190 feature calls, AssistChip 22, 7 local chip defs, TelosTechPill 53 de-facto tag | Decide canonical chip, migrate |
| Buttons/FAB/toolbars | `TelosFloatingGlassToolbar` (0 calls), M3 buttons via theme | TextButton ~769, Button/Outlined ~263, FilledTonal 62, FAB 15, 14 local `*Button`, 9 local toolbar/bar defs | Rule needed: raw M3 canonical vs TelosButton; migrate locals |
| Empty/loading/error | `SearchEmptyState` de-facto (46 calls); `SmallMessage` 1, `LargeMessage` 0 | 15 local empty/loading defs, CircularProgress ~61 feature, Linear ~85 | Promote one empty/loading, delete or adopt dead canonicals |
| Rows/settings | `preferences/*` strong (SwitchPreference ~155 feature calls); `TelosPackageListRow`/`TelosAppListRow` 0 | 33 local `*Row` types, ListItem ~20 | Settings rows done; domain rows partly legit |
| Switch/slider/checkbox | `SwitchPreference`/`SliderPreference`/`CheckboxPreference` | raw Switch ~54, Slider ~34, Checkbox ~25 feature calls; `SwitchRow` defined 4x | Migrate settings-like surfaces, justify editor/player |
| Avatar/badge/progress | `StatusTagChip` de-facto badge; `ExperimentalBadge` 0; no canonical avatar/progress | CommsAvatar only avatar, 6 local badges, ~146 raw progress feature calls | Create canonical avatar/progress or adopt locals |

Batch order: search (done first) -> dialogs -> cards -> headers/scaffold ->
tabs/chips -> banners/snackbar -> states/rows/controls. Each batch:
reconcile on fresh main, one push, PR, merge only green, then promote the
role's audit category to GATED with a regenerated baseline.
