# WIPTV Player — UI design specification

**Version:** 0.2 · **Date:** 27 October 2026 · **Status:** Approved direction; being implemented in stages (see section 16)  
**Repository:** [theolivecafewfd-code/tv-launcher](https://github.com/theolivecafewfd-code/tv-launcher)  
**Code baseline:** [15519d43b08da4c701396ac9dec0e36992673a8d](https://github.com/theolivecafewfd-code/tv-launcher/commit/15519d43b08da4c701396ac9dec0e36992673a8d), including merged Movies and Series PR #29.

This pack specifies a native redesign of the existing `player/` app. It is documentation, not an instruction to begin implementation or a tested UI build. The glass direction is Wayne's preference; the detailed tokens and interaction refinements below are proposals for review. No app files were changed while preparing it.

## 1. Product intent

An IPTV player with the capability of a serious TV app and a calmer, easier interface. Live TV and on-demand films/series have equal importance. Give each a consistent visual language without making their browsing patterns identical.

The feeling is premium, quiet and cinematic: cool blue-grey backgrounds, translucent navigation, softly rounded panels and generous separation. Artwork and live video provide the colour. The UI should never compete with them.

Use Apple-inspired material depth as inspiration, translated into Android TV and Fire TV conventions. The reference is not a request to copy Apple's assets, proprietary fonts or every glass effect.

### Priorities, in order

1. Reliable remote control, visible focus and uninterrupted playback.
2. Readability from a sofa, including busy or bright backgrounds.
3. Fast access to categories, favourites, resume and episodes.
4. Consistent spacing, typography and component states.
5. Glass, depth and short transitions.

A plain, well-composed panel that works on the Fire Stick is acceptable. A beautiful effect that obscures text or slows navigation is not.

## 2. Scope and source of truth

| Included in this redesign | Keep as future feature work |
| --- | --- |
| Live TV, Movies and Series tabs | Unified Home page |
| Live preview, guide, channel and category lists | Global cross-library search |
| Existing category hiding and ordering | Separate top-level My List destination |
| VOD category rows, Continue watching and My List rows | Household profiles or multi-user history |
| Movie details, seasons, episodes and playback overlays | Recommendations, new metadata services or trailer previews |
| Login, account, update and error surfaces | Provider/account model changes |
| A live Categories button and drawer, delivered after the initial styling pass | New playback or catch-up capabilities |

Keep **Live TV · Movies · Series** as the top-level destinations and preserve the current launch destination. My List stays inside Movies and Series. Do not display non-functional search or profile controls from the reference mockup.

Authority order for implementation: this reviewed specification and its acceptance checklist; current application behaviour at the implementation branch; then the HTML references for visual intent. If a newer code change conflicts with the documented baseline, report the difference and preserve working behaviour until the specific change is resolved. A mockup click handler never overrides native remote behaviour.

## 3. Visual references

- [Glass reference](player-design/references/glass.html): preferred visual direction.
- [Clean V1 reference](player-design/references/clean-v1.html): preserved alternative and fallback reference.
- [Pack overview](player-design/README.md): contents and implementation order.

Both references contain illustrative content and extra concept features. Their browser sizes, hover behaviour, sample guide cells, fake playback and mobile layouts are not native requirements. Open them locally in a browser; they do not require a provider account. They use sample titles rather than real stream credentials.

Keep both references in the repository when this pack is added. Use the glass reference for material, light, layering and restraint; use the specification below for actual TV sizing and behaviour.

## 4. Design tokens

Centralize these as native theme values before restyling screens. Values below are the proposed starting system, not measurements taken from a running APK. JSON equivalents are in [tokens.json](player-design/tokens.json). Android colours in Kotlin must use explicit alpha; JSON hex colours below are RGB plus separate opacity values.

### Colour

Version 0.3 (after the "max" player Wayne liked). These are the values in `WiptvColors` (`design/.../Wiptv.kt`), the one place both apps take their colours from; [tokens.json](player-design/tokens.json) mirrors them. Version 0.2's navy charcoal is recorded in section 16.

| Token | Value | Use |
| --- | --- | --- |
| Background | `#0D0D0F` | Root canvas, below the gradient |
| Raised background (`backgroundTop`) | `#141416` | Top of the static backdrop gradient, quiet side panels |
| Panel surface (`surface`) | `#1C1C1F` | Glass, trays, dialogs, sheets, placeholders |
| Elevated surface | `#2C2C30` | A focused list row's fill, the selected menu item, artwork placeholders |
| Accent | `#C5E86C` | Primary actions (Play, Resume), progress, the guide's now line, labels such as #1 TRENDING |
| Primary text | `#F2F2F2` | Main labels and programme titles |
| Secondary text | `#C4C4CA` | Times, metadata, captions, inactive headings |
| Muted text (`quiet`) | `#8E8E94` | Hints and non-critical labels |
| Focus | `#F2F2F2` | Focus outline on cards and buttons, the focused menu item's fill |
| Text on light or accent fills (`onLight`, `onPrimary`) | `#121212` | Text on the white focus fill and the accent |
| Subtle border | White at 10% | Edges of panels and quiet buttons |
| Positive | `#B4EED6` | Live dot or saved confirmation |
| Warning | `#FFD09B` | Recoverable warnings |
| Error | `#FFB8B4` | Failure labels, with explanatory text |
| Scrim | Black at 25–85% | Behind trays and dialogs; more over images and video |

The result is near-black neutral grey with no tint: the artwork and video bring the colour, and the one lime accent marks what to press and how far through you are. Branded tiles, posters, backdrops and video keep their own colours.

**Background.** `Modifier.wiptvBackground()`: a vertical gradient from `#141416` at the top to `#0D0D0F` by just over halfway, under a static monochrome grain tile at 2% (one bundled 128 px PNG, repeated). Screens with cinematic artwork fade it into this base.

**Type.** Platform sans-serif in both apps. Semantic styles in `WiptvType`: `pageTitle` (24 sp semibold), `sectionHeading` (17 sp medium), `body` (16 sp), `metadata` (14 sp, secondary), `caption` (14 sp, secondary, names under posters and tiles), plus `hero`, `control` and `hint`.

**Focus.** Posters and app tiles: a thin white outline (2 dp) just outside the art and a slight lift. Guide and episode rows: the elevated fill and a slim pale bar at the leading edge, no outline. Primary actions: the accent fill and dark text at rest, with the outline when focused. The player's top menu: a white fill and dark text on the focused item. Secondary actions: dark translucent slate with a 12% edge at rest, pale with dark text when focused. Focus stays different from selected (soft wash and underline), playing (▶) and favourite (★).

Borders use white at 10% by default; glass edges fade from about 16% at the top to 5% at the bottom. Use text, icons and state shapes alongside colour. A green dot alone cannot explain a state.

Target text contrast of at least 4.5:1 for ordinary text; focus and essential boundaries should remain clear at 3:1 against adjacent colours. Check the composited result, including artwork and video, rather than just token pairs. Increase the panel opacity when contrast fails.

### Typography

Use the platform sans-serif family initially; no proprietary Apple font or added network font dependency. The mockup's compact browser text is not the TV scale.

| Role | Size / line height | Weight |
| --- | --- | --- |
| Detail or hero title | 30 / 36 sp | Medium or semibold |
| Screen title | 24 / 30 sp | Semibold |
| Section heading | 20 / 26 sp | Medium |
| Primary button, tab, category or channel label | 16 / 22 sp | Medium |
| Programme title and body | 16 / 22 sp | Regular/medium |
| Poster caption and supporting metadata | 14 / 20 sp | Regular |
| Secondary remote hints | 12 / 16 sp | Regular |

Keep essential navigation and programme information at 14 sp or larger. Use sentence case. Titles may use two lines on posters; guide entries normally use one or two depending on available row height. Truncate long provider titles safely. Do not reduce type until it fits.

### Space, shape and motion

- Spacing scale: 4, 8, 12, 16, 24, 32 and 40 dp.
- Base composition: approximately 960 × 540 dp in landscape; actual device density may differ. Use this as a layout reference, not a forced screen resolution or a pixel multiplier.
- Safe content inset: 32 dp horizontally and 24 dp vertically at the reference size. Keep every focused item's scale and outline inside visible bounds.
- Standard gaps: 16 dp between major groups, 12 dp between cards, 8 dp within controls.
- Small controls: minimum 44 dp height; comfortable category/episode rows 48–56 dp.
- Corner radii: small 8 dp; cards/buttons 12 dp; preview/drawer/dialog 20 dp; nav capsule and compact chips 999 dp.
- Focus animation: 120 ms; ordinary fade 160 ms; drawer 180 ms. Avoid spring overshoot, bouncing, parallax and continuously moving backgrounds.
- Focus scale: 1.04 for posters; 1.02 for large tiles; 1.00 for guide rows, drawers and compact tabs.
- Focus outline: 2 dp with 2 dp visual separation where space permits. Reserve room in lazy containers so it is never clipped.
- Transitions must be interruptible. Navigation must respond immediately; an animation must not delay a key action. With animation disabled, all states remain understandable.

## 5. Glass material and component states

### Material recipes

**Navigation glass:** panel-base tint at 86% opacity; white wash gradient from 12% at the top to 4% at the bottom; 1 dp white border at 28%; restrained top highlight. Keep depth static.

**Raised drawer/dialog:** panel-base tint at 96% opacity; white wash from 8% to 2%; 1 dp white border at 28%; scrim behind it where needed. It must be readable over the brightest scene without blur.

**Guide/card surface:** solid-surface base at full opacity for the guide, with optional white wash up to 4%. Poster artwork stays sharp; only its frame receives the material treatment.

**Over-video controls:** black-to-transparent scrim plus a panel-base tint of at least 94% underneath text. Preserve the video image and its existing rendering surface.

These are starting recipes. Composite the wash over the tint, with all foreground text outside any blur layer. There is no requirement for refraction, distortion, moving highlights or real-time backdrop sampling.

### Blur policy

Ship the first pass with **no real-time blur**. It should still read as premium glass through tint, borders, gradients, spacing and contrast.

Android's standard Compose blur affects its own composable content; it is not a drop-in equivalent of CSS backdrop-filter, and uniform blur requires Android 12 or later. Keep the current project dependencies; do not copy newer APIs from documentation into the older pinned Compose stack. The app also targets older Android versions.

A later enhancement may blur a bounded, cached artwork background if supported and demonstrably smooth. Do not blur text, create a blur per poster/guide row, capture live video frames, change the video surface type or upgrade the UI/media stack just for glass. A native glass enhancement is separate from the first styling delivery.

### Focus is different from selection

| State | Visual rule | Meaning |
| --- | --- | --- |
| Normal | Dark/tinted surface, primary or secondary label | Available action |
| Focused small control | Light fill, dark text, 2 dp focus outline | OK acts here |
| Focused poster | Sharp artwork, bright outline, 1.04 scale | OK acts on this title |
| Focused guide row | Raised cool fill plus outline; no scale | OK acts on this channel |
| Selected, unfocused | Muted light wash plus underline/check/side marker | Current section or category |
| Selected and focused | Focus treatment plus retained selected marker | Both states apply |
| Playing | Live/playing icon or text, independent of focus | Current stream |
| Saved/watched | Heart/check and progress where appropriate | Persistent user state |
| Pressed | Brief luminance change without layout shift | Action accepted |
| Disabled | Muted surface; understandable label; skipped in focus traversal | Unavailable action |
| Loading | Stable placeholder or label; navigation stays reachable | Work in progress |
| Error | Readable message with Retry/Back when applicable | Action failed |

Primary Play/Resume buttons can already have a light resting fill. Their focus must add an unmistakable outline and slight elevation; do not rely on that same light fill to communicate focus. Only one item owns keyboard focus at a time.

## 6. Screen specifications

### A. Shared header

At the top, place a compact WIPTV wordmark at left, a floating capsule with Live TV / Movies / Series, and the existing update action at right. Keep current account access reachable; do not invent a household-profile control.

The capsule may sit over a static artwork gradient in VOD and over the root background in Live TV. Give the header its own readable backing. It must not overlap hero text or scrolling rows. Start with the existing header structure if necessary, then converge on this layout without altering section lifecycle.

On a fresh section entry, preserve the current content-focused entry behaviour when content is ready. Up from the first content row reaches the header or secondary toolbar; Down returns to the remembered content item. Moving focus over a tab does not switch sections; OK does. Left/right at the ends do not wrap unexpectedly.

### B. Live TV

Visual hierarchy: header; category access; preview with current-programme information; then a clean guide.

**Initial styling pass:** keep the existing category sidebar and working selection behaviour while replacing colours, typography and surfaces. Do not combine the first theme extraction with navigation restructuring.

**Target layout pass:** replace the persistent sidebar with an obvious **Categories** button above the guide. Its label can include the active category, for example “Categories · Irish channels”. Favourites remains a prominent category; use actual provider categories and preserve hidden/reordered preferences.

The category drawer is approximately 240 dp wide, aligned to the button at the left content edge, with a maximum height bounded by the safe viewport and a lazy vertical list. It overlays the browsing screen and traps focus until dismissed. Opening it must not tune another channel.

- OK on Categories opens the drawer and focuses the active category, or the first available entry.
- Up/Down moves within the list. Focus alone does not commit a category.
- OK on a category commits it, closes the drawer and focuses the remembered channel in that group, or its first available channel.
- If the group has no channels or fails to load, focus moves to the empty/error panel's actionable control; Categories remains reachable.
- Back cancels the drawer without changing the category and restores focus to Categories.
- Re-entering the drawer preserves scroll and selection. Keep Edit categories and account access as labelled secondary actions, not hidden gesture-only controls.
- This explicit commit behaviour is an intentional refinement from the current sidebar; deliver it separately from cosmetic changes.

Place the preview and programme summary side by side. Preserve video aspect ratio without rounded-corner clipping that changes playback behaviour; a surrounding rounded frame is sufficient. Programme summary: channel, programme title, time/progress and up to three lines of description. Show “Programme information unavailable” when EPG is missing.

Retain the current channel-centric guide model and lazy EPG loading. Do not turn illustrative mockup schedule cells into a new timeline feature. Use an aligned channel area, programme area and progress/time indicators. Target at least four complete channel rows at the reference size; compact the preview before shrinking essential text. A 120–136 dp preview height and 44–48 dp guide rows are starting values.

Focus on a row does not tune it. Preserve current OK behaviour: OK starts that channel in preview; OK again on the playing channel opens full screen. Existing preview and media-button actions remain available. Show favourite and playing states independently of focus.

### C. Movies and Series catalogues

Keep the existing lazy horizontal rows inside the vertical catalogue: Continue watching, My List, then visible provider categories in their saved order. Do not fetch the entire catalogue to imitate a mockup grid. Do not add invented “Trending” or “Recommended” rows.

Use a restrained hero at the top, with the focused title's backdrop, a left/bottom readability gradient, title, year/rating when available and a short synopsis. No autoplay trailer. No random hero movement. Preserve the last rendered background during rapid focus movement, or debounce artwork replacement by approximately 120 ms; do not delay focus or fire a new details request per key press.

Starting poster size: 104 × 156 dp, with 14 sp captions and a 12 dp gap. Maintain roughly seven visible posters plus a partial next item at the reference width; adapt to the actual viewport. Use predictable row heights, up to two caption lines and visible focus overflow. Progress bars and saved/watched badges remain readable against any poster.

OK on an ordinary poster opens details. OK on Continue watching resumes directly, matching current behaviour. On return from details or playback, restore the same row, item and scroll offset. Artwork, progress refreshes and category loads must not steal focus.

Existing Edit categories remains a labelled action. A VOD category picker or jump menu is future work; do not repurpose the live drawer into a new VOD filtering model in this pack.

### D. Movie and series details

Use a full-screen cinematic backdrop with strong gradients, a sharp poster, title, metadata and the existing actions. Keep actions visible before long plot/cast content. Allow layout to scroll when content, localisation or font scale requires it.

Movie action order: Resume when available, otherwise Play; Start over when applicable; My List; Trailer when available. Keep optional metadata optional: omit missing year/runtime/rating rather than fabricating values or displaying null. Label the provider score as a score, not a certification or a named third-party rating.

Series: show the existing Resume action when appropriate; a clear season selector; and episode rows with episode number/title, duration when available, watched state and progress. Keep the established next-episode and resume logic. The selected season remains marked when focus moves into its episode list.

Back returns to the originating poster with focus restored. Hiding/showing Trailer or changing My List must not silently transfer focus to an unrelated action. Use a readable “Added to My List” / “Removed from My List” confirmation without a modal interruption.

### E. Full-screen playback

Keep existing key mappings and playback lifecycle. Style the Live TV info bar, channel/group lists and VOD progress overlay with the shared material and typography. Keep the picture dominant.

For VOD, show title/episode, elapsed and total time, a clear progress bar and the existing key hints. Unknown duration must not create a fake percentage. Keep current visibility timing and paused/error visibility; this pack does not introduce a new transport-control focus model.

For live playback, preserve Back's existing overlay ladder, channel zapping, previous-channel action and Menu favourites. Full-screen group/channel overlays are not the new browsing Categories drawer; retain their existing left/right navigation.

Error and buffering text sits on a stable, readable panel. Separate “Loading…” from failure. Do not display passwords, credential-bearing stream URLs or raw sensitive exceptions in new UI copy.

### F. Login, account, editors and updates

Carry the theme through login fields, account screens, category editors and updater states so the app does not revert to an unrelated style. Preserve field validation, credential storage, account sign-out, update download/install and category editing behaviour.

Keep labels visible above or beside text fields. Make the focused field and action unambiguous with a remote. Never expose a password as decorative account information. Keep a clear route back from account/editor screens.

## 7. Remote contract to preserve

This table records the reviewed source baseline, not an on-device verification. Re-check if code changes before implementation.

| Context | Existing action to retain |
| --- | --- |
| Live guide | OK tunes preview; OK on the current channel opens full screen; Menu toggles the row's favourite |
| Live browse | Play/Play-Pause opens the existing preview full screen when a channel is available |
| Live full screen, no list | Up/Down zap channels; Left opens channel list; Right returns to previous channel; OK/Info shows information |
| Live full-screen lists | Left from channels opens groups; Right from groups returns to channels; Right from channels closes list |
| Live favourites | Menu acts on the playing channel without a list, or the highlighted channel in the channel list; no long-OK replacement |
| Live Back | Groups → channels → picture → browsing screen |
| VOD playback | OK or Play/Pause toggles pause; Left seeks back 10 seconds; Right seeks forward 30 seconds; Up/Down/Info reveals overlay |
| VOD Back | Stops playback, saves the existing resume point and returns through the current flow |
| Details/editor/dialog | Back dismisses the topmost surface and restores its originating focus |

Handle key-down/key-up consistently with the current code; one Menu press must toggle a favourite once. Held navigation may repeat; held OK must not trigger repeated activation.

Use explicit focus restoration and stable lazy-item keys. Do not override every D-pad event with one generic app-wide handler. The detail screen, drawer, guide and player each have different navigation needs. The platform Home button remains a platform action.

## 8. Loading, empty and failure states

Every restyled screen needs a useful state before data or images are available.

| Condition | Required presentation |
| --- | --- |
| Initial catalogue load | Stable heading and row placeholders; top navigation remains reachable |
| Empty Continue watching/My List | Omit the empty row; keep the rest of the page intact |
| Empty category | “No channels in this category” or “No titles in this category”, with a route to categories/back |
| All categories hidden | Explain it and offer the existing Edit categories action |
| Missing artwork | Consistent dark placeholder with the title; no broken-image icon or layout collapse |
| Missing EPG | Channel remains usable; “Programme information unavailable” |
| Provider/request failure | Short explanation, Retry where supported, and a working route back |
| No episodes | “No episodes available”; retain Back and other valid actions |
| Playback error | Readable existing error state; Back remains responsive |
| Long titles/descriptions | Controlled wrapping/ellipsis; no overlap with controls or focus borders |

Do not add fake Retry controls where no retry action exists. Add a small scoped UI retry callback only when necessary, preserving existing requests and cancellation behaviour.

## 9. Native implementation map

All source paths in this table are under `player/src/main/java/dev/wiptv/player/`.

| Existing file/component | Design work | Behaviour to protect |
| --- | --- | --- |
| PlayerRoot.kt: Palette, PlayerButton, SectionTabs, UpdatePill | Extract shared theme/tokens; consistent focus and nav capsule | Section disposal, saved login, updater actions |
| LiveScreen.kt: LiveScreen, ListItem, Preview | Restyle sidebar first; later category drawer and layout | Preview tuning, last channel/group, focus restoration |
| Guide.kt: GuideRow, TimeRuler, NowPanel | Crisp guide surfaces, sizes and readable metadata | GuideStore caching and visible-row EPG loading |
| WatchScreen.kt: ChannelListOverlay, GroupListOverlay, InfoBar | Shared glass panels and states | Existing overlay ladder, zapping, Menu favourite handling |
| CatalogScreen.kt: PosterRow, PosterCard, hero | Shared poster component, row spacing and hero treatment | Lazy loading, direct resume, category ordering/hiding |
| VodDetail.kt: VodDetailScreen, SeasonTab, EpisodeRow | Reusable detail/actions/season/episode styling | Detail requests, resume, episode chaining, Trailer |
| VodPlayer.kt: ProgressBar and overlay | Material and typography over existing video | Seek keys, pause, save timing, disposal |
| LoginScreen.kt, AccountScreen.kt, Groups.kt | Consistent forms, dialogs and editor controls | Login/sign-out, hide/order persistence |
| LivePlayer.kt, Xtream.kt, Resume.kt, LoginStore.kt, Updater.kt | Normally no functional changes | Engine, provider API, storage formats, updates |

Suggested new shared files: `PlayerTheme.kt`, `PlayerComponents.kt`, and optionally `PlayerFocus.kt` for small reusable focus helpers. Names are suggestions; follow existing project conventions.

Extract presentational components with state and callbacks. Do not move network requests into glass components or rewrite repositories/ViewModels as a prerequisite for this design. Avoid a broad architecture migration hidden inside a styling PR.

In particular, retain disposal of the live section when leaving Live TV. Keeping all sections alive merely to preserve scroll could leave a live stream running while VOD starts. Preserve one active playback session and use lightweight saved UI state instead.

## 10. Delivery sequence

| Stage | Deliverable | Completion evidence |
| --- | --- | --- |
| 0 — Record baseline | Build current main; capture screenshots, remote paths and known issues on Wayne's Fire Stick | Baseline commit/device/OS/build and honest test notes |
| 1 — Shared style + Live TV | Theme/components; restyled existing live layout and unchanged controls | Native live screenshots plus remote smoke check |
| 2 — Live Categories layout | Categories button/drawer and reclaimed guide space | Drawer focus/Back/empty tests; four-row readability check |
| 3 — Movies + Series | Hero, posters, rows, details, seasons and episodes | Both VOD paths and resume/return-focus checks |
| 4 — Playback + remaining surfaces | Full-screen overlays, login, account, editors and updater | Playback/lifecycle regression checks and visual comparison |

Keep PRs small enough to review. Each PR should name its baseline, include real native screenshots and distinguish “checked in source”, “built”, “emulator tested” and “tested on Fire Stick”. Do not substitute an HTML screenshot for proof that the APK matches the design.

Use the repository's existing build workflow and artifact process. Verify actual Gradle tasks before documenting a command. No CI/dependency migration is needed for this pack.

Do not add screenshot tests that just mirror every style value. Useful checks include state transitions introduced by the drawer and critical resume/playback behaviour when touched; use existing project tests where available and complete the manual remote checklist.

If the target device is unavailable, deliver the build and mark hardware checks pending. Do not call performance or remote behaviour verified from code inspection alone.

## 11. Performance and readability acceptance

- Start from no-blur materials; avoid new heavy graphics dependencies.
- Keep catalogue/guide lists lazy, images bounded to their display size and cache reuse intact.
- Do not preload every category, refetch metadata for every focused title or recreate an ExoPlayer during focus animation.
- Keep playback smooth while opening lists and overlays. Compare the same stream and navigation path against the baseline on the same device.
- Record visible stalls, audio interruptions, unexpected stream restarts and focus loss. A repeatable regression blocks completion until fixed or the effect removed.
- Check bright sport footage, dark film footage, missing artwork, long category names, long programme titles, empty lists and large libraries.
- Check 720p and 1080p output where available, actual screen edges/overscan, and a larger system font scale. Do not use an exact fixed canvas that crops on another output.
- Read the guide from ordinary viewing distance. Increase opacity or simplify material before reducing text size.
- The fallback glass material is the default implementation, not a lesser hidden mode.

## 12. Definition of done

Use [ACCEPTANCE.md](player-design/ACCEPTANCE.md) for the per-stage check record. The redesign is complete when existing features work, the three sections feel consistent, focus is always visible, all data states are handled and the target Fire Stick has passed the relevant playback and remote checks.

Owner review should evaluate the actual APK, beginning with Live TV. Preserve Clean V1 as the archived reference; do not ship a theme switcher unless separately requested.

## 13. Decisions and boundaries for Claude

1. Implement native Compose UI; do not embed the HTML reference in a WebView.
2. Keep Live TV, Movies and Series equally considered, with their current data/interaction models.
3. Use the proposed shared token system; keep one source of truth for repeated values.
4. Deliver the no-blur glass treatment first. Do not change the video renderer to reproduce browser glass.
5. Keep the Categories interaction as a separate, explicit layout stage.
6. Preserve Menu favourites, direct Continue watching, resume/episode logic and one active playback session.
7. Do not add Home/search/profiles/top-level My List as part of styling.
8. If a visual instruction would break established behaviour, document the specific conflict and propose the smallest adjustment.
9. Do not claim real-device verification without performing it.

## 14. Evidence and limitations

Reviewed current merged source on 27 October 2026, including PlayerRoot, LiveScreen, WatchScreen, CatalogScreen, VodDetail, VodPlayer and Groups. The earlier review also covered Guide, LivePlayer, the player build configuration and provider/resume separation. The merged commit confirms the reviewed Movies and Series implementation is now on main.

This is a source-grounded design specification. No APK was compiled, installed or measured while preparing the pack. Native layout dimensions, text contrast over real content and hardware performance require implementation-time validation.

Official implementation references, consulted 27 October 2026:

- [Compose blur overview](https://developer.android.com/develop/ui/compose/graphics/blur/overview): surface blur versus backdrop blur, and platform requirements. New examples may target newer library versions than this project.
- [Focus in Compose](https://developer.android.com/develop/ui/compose/touch-input/focus): focus traversal fundamentals.

## 15. Change record

| Version | Date | Change |
| --- | --- | --- |
| 0.1 | 2026-10-27 | Initial draft against merged Movies and Series baseline; glass direction, remote contract, native implementation map and staged acceptance plan |

| 0.2 | 2026-10-27 | Wayne approved the glass direction for both apps. Implementation status and agreed deviations recorded in section 16 |

After Wayne reviews this pack, record any amendments here. When eventually adding it to GitHub, keep this file at `docs/PLAYER_DESIGN.md` and its companion folder at `docs/player-design/`. Repository publication and implementation are separate next actions; neither has been performed for this draft.


## 16. Implementation status

Kept up to date as stages land. "Built" means the GitHub build passed; "emulator" means native screenshots from the screenshot run (1080p TV profile, pretend provider); "Fire Stick" means Wayne has tried it on the stick.

| Stage | Pull requests | Built | Emulator | Fire Stick |
| --- | --- | --- | --- | --- |
| Stand-alone player, version 0.3 (added) | #97 (colours, top menu, Library), #98 (Edit Library), #99 (Channels grid), #100 (Guide with catch-up days), #101 (Movies and TV Shows grid, Filter and sort), #102 (player panel, sleep timer) | Yes | — | Merged on Wayne's go-ahead, up to build 246; no separate check recorded |
| 1 — Shared style + Live TV | #31 (design module, header, Live TV), #35 (calmer guide), #43–#44 (soft row focus, no programme boxes, quality badges) | Yes | — | Yes (build 112) |
| Launcher in the player's style (added) | #32, #47–#50 (cinematic home, details, search, app editor; polish) | Yes | — | Yes (build 125) |
| 2 — Live Categories drawer | Dropped (Wayne is happy with Live TV as it is) | | | |
| 3 — Movies + Series | #36–#39, #41, #46 (resume hero, episode focus, More info, years) | Yes | Yes | Yes (build 116) |
| 4 — Playback + remaining surfaces | #75 (overlays), #77 (sign-in, account); edit screens left | Yes | — | Yes (build 192) |
| One app feel (added) | #67–#70, #73, #74, #79 (glass, shared header, posters, rows, cards, launcher hero) | Yes | — | Yes (build 196) |

**Agreed deviations from version 0.1**

- **Version 0.3 and a stand-alone player (#97–#102).** Wayne liked the "max" IPTV player, so the player is being reworked to stand on its own; the launcher will be retired eventually. The colours above replace version 0.2 (navy charcoal `#0B111B`, accent `#DCE7FA`): near-black neutral greys, one lime accent (`#C5E86C`) for primary actions, progress and the now line, and white for focus. Both apps take the new colours.
- **Top menu (#97).** The player's header is now `WiptvTopMenu` (`design/.../Header.kt`): one centred capsule of Library · Channels · Movies · TV Shows · Guide · Favourites · Settings, with a small clock pill and, when a newer build is ready, a lit Update button at the right. The focused item takes a white fill with dark text. The player no longer has the launcher's Apps, search and dice. The launcher keeps `WiptvHeader`.
- **Library (#97, #98).** The start page: a TMDB trending banner (the player now gets the TMDB key at build time), Continue watching and My List. Edit Library shows, hides and reorders its rows (banner, Continue watching, My List films, My List shows, favourite channels, new on the provider, trending, provider categories).
- **Channels (#99).** Groups on the left; the group's channels as a four-across grid of logo tiles, each with now, its progress and the time left. Sort (provider order or A–Z) with counts. Nothing plays on this page: OK watches full screen; Menu (≡) toggles the favourite. Favourites opens this screen on ★ Favourites.
- **Guide (#100).** The full guide is its own menu item: logo tiles down the left, programme blocks across, the accent now line, and day pills at the top (Today and 7 days back) for catch-up. ⟲ programmes replay from the start.
- **Movies and TV Shows grid (#101).** One category at a time as a six-across grid of 126 × 189 dp posters; the focused poster's name turns semibold and gains its year. The header reads "Movies: <category>" (or TV Shows) with the count and sort, and a Filter and sort pill opens a 340 dp panel on the right: Sort by (provider order, newest, name, year, rating), the categories with counts, and Edit categories. The choice is remembered per section. The hero, backdrop and the Continue watching and My List rows left this page for Library; the earlier deviations about the catalogue hero, its rows and widening posters below now apply to the launcher only.
- **A real pitch behind Sports (#119).** Wayne found the drawn pitch too plain for a premium player. It's now a photo of a floodlit pitch at grass level (Jonathan Petersson on Unsplash, free under the Unsplash License; 1280 × 720, cropped to 16:9 and slightly desaturated) under a dark mask: the background colour at 80% at the top, 50% in the middle and 75% at the bottom. The drawn `wiptvPitch` and its colours were removed. Wayne's first choice was a stock photo, which a public repo can't carry without a licence.
- **Buttons without lime or borders (#120).** Wayne didn't like lime buttons. Every button in both apps (details-page actions, Play and Resume, dialogs, Sign in, the update pill, Skip intro, Play Next) now rests on a plain dark fill with white text and turns white with dark text when focused. No outlines on buttons, no glass edge, and Play is no longer a different colour (only its text is a little bolder). Pills and list items that already turn white on focus (season tabs, the episode arrows, Live TV's groups) lost their extra outline too. Lime stays for progress, the guide's "now" line and small markers. Posters and match cards keep their white focus outline. `WiptvColors.primaryFill` and `onPrimary` are gone; `buttonFill` is the resting fill.
- **Home's card shows whole again on the way up (#121).** Going back up from Continue watching to Watch or More info left the top of the big card under the menu, because the buttons sit low on the card and were already on screen. Going down to Continue watching had the same cause in reverse: the scroll stopped as soon as the focused card fitted, leaving the names under it off screen. Home now scrolls by whole sections instead: focus arriving in the card, Continue watching or Sports scrolls that section to the top (as far as the page goes), and focus alone doesn't scroll the page.
- **Back goes Home, then asks (#121).** Back that nothing on screen uses (no details page, panel, full guide or player open) used to quit the app. Now it goes to Home from any page, and on Home it asks "Quit WIPTV Player?" with Stay focused and Quit beside it; Back again stays.
- **Up into the top menu lands on the page you're on (#121).** In both apps, moving up into the menu now focuses the current page (Movies on Movies), not whichever item happened to be above. Left and Right move along as before.
- **Sky Sports News in the mini player (#122).** Opening Sports starts Sky Sports News in the mini player, unless you pick a game first. It's found once per sign-in in your provider's sports groups (UK and Irish first, HD preferred); if there isn't one, the mini player waits for a game as before. Leaving the page stops it.
- **Home glides between sections (#123).** Wayne found the move between the card and Continue watching a jump. It's now one eased glide of about half a second (fast out, slow in) that stops exactly where the page ends.
- **Every list glides (#124).** Wayne asked for the same smoothness everywhere. The shared `PivotScrolling` and `RowScrolling` now scroll with a soft no-bounce spring (about half a second) instead of the quick default, so Movies, TV Shows, Library, Guide, details pages and every sideways row glide too, in both apps. A spring, not a timed curve, so a press part-way through carries on smoothly.
- **Live TV and the guide go back to the list with a preview (#125).** Wayne didn't like the big logo tiles (Channels grid, guide logo tiles). Live TV is the earlier layout again in the new colours: groups on the left, a small preview with what's on at the top, and the group's channels as rows with two hours of programmes. OK previews, OK again goes full screen, Right opens the full guide. The full guide keeps the preview and the detail panel at the top, then the day pills (catch-up), then rows with number, small logo and name. Programmes are dark blocks everywhere; the highlighted one is white with dark text (in Live TV, what's on now on the focused row). Sort, channel counts and TV guide stay on the left.
- **Sports scrolls by whole days (#126).** Going back up, the day's heading above the cards was cut off, the same early stop Home had. Sports now uses Home's section glide (`SectionScrolling.kt`, shared by both): focus arriving in a day's row glides that whole day to the top.
- **Sports channel groups (#126).** A "⚙ Channel groups" pill at the left of the top menu on Sports opens a panel of every Live TV group (your Live TV order, hidden ones last); OK ticks a group. A game's channel list then shows the channels that are definitely showing it and the team channels first, then every channel in the ticked groups ("Football on" ones first, else "Your groups"). While any group is ticked, the generic "Sports channel" guesses are left out. Saved on the TV (`SportsPrefs.groups`).
- **Sports channel list previews (#126).** On the Sports page the channel list for a game stays open: OK plays the channel in the mini player (the page beside the panel is barely dimmed so it can be watched), marked ▶ with "In the mini player · OK for full screen". OK again on it goes full screen; Back from there returns to the list on that channel. The order is kept from when the list opened, so trying channels doesn't reshuffle it. Home's Sports row keeps the old behaviour (OK watches and closes).
- **Search (#142).** The 🔍 in the top menu opens a Search page (`SearchScreen.kt`): an on-screen keyboard at the left (A to Z, 0 to 9, Space, Delete, Clear) and, beside it as you type, a row each of Films, TV shows and Live channels from your provider. It searches the lists kept on the TV (`CatalogIndex`, which now holds the live channels too, refreshed daily), so nothing downloads while you type. Words match in any order, spaces and dashes don't matter ("spiderman"), a year narrows it ("dune 2021"), and anything only in groups you've hidden comes last. OK on a poster opens its page and closing it returns to the same results; Menu (≡) works as on other posters; a channel plays full screen. Left from a row's first card returns to the keyboard. The launcher's search uses the same better matching for its IPTV row.
- **Dolby and DTS sound on any device (#141).** Films and channels whose sound is Dolby (AC3, E-AC3) or DTS played silently on devices without those decoders (many projectors and Android boxes skip the licence). The player now carries its own FFmpeg audio decoder (Jellyfin's build of Media3's, `org.jellyfin.media3:media3-ffmpeg-decoder`), used only when the device has no decoder of its own, so the Fire Stick is unchanged. Those tracks now also appear in Audio on such devices.
- **Champions League in Sports (#140).** Home's Sports row, the Sports page and the score centre show Champions League games beside the Premier League (ESPN's `uefa.champions` scoreboard, and live-footballontv.com's Champions League page for the UK channels: TNT Sports, Prime Video). Each card names its competition in the middle; Home's row is titled for the competition on today, or "Football" when both are; the score centre puts each competition under its own small heading when both are on. If one competition doesn't load, the other still shows. Champions League groups ("UCL") count as league groups when finding your sports channels.
- **Film player: Down to the buttons, Back hides the panel (#139).** The buttons sit under the progress bar, so Down now goes to them (Play/Pause, Skip intro, Sleep timer, Audio, Subtitles) and Up comes back to the bar; Down no longer opens Audio & subtitles on its own (Subtitles is on the button row). Back with the progress bar and buttons showing, playing or paused, just hides them; Back again leaves the player.
- **Sports row retries quickly (#139).** If the games don't load (often the Wi-Fi isn't up yet just after switching on or updating), Home and the Sports page try again every 20 seconds until they do, instead of waiting 5 minutes with no Sports row. A later failure retries after a minute and keeps the games already shown; the TV listings page retries after a minute instead of 10.
- **Menu (≡) for watched and unwatched (#138).** Menu on a film or series poster (Movies, TV Shows, My Page), a Continue watching card (Home, My Page), an episode or a film or series page opens a panel down the right: Play from the beginning, Mark as watched or unwatched, Mark all up to here as watched, the season or the whole series, Remove from Continue watching, Add to or Remove from My List, and Go to the episodes. Watched films and series get a small ✓ disc at the top left of the poster (`WatchedBadge`); a series counts as watched when every episode is. Live TV keeps Menu for favourites.
- **One background everywhere (#137).** Home's near-black with the soft spotlight from the top (`wiptvSpotlight`) is now the background of Library, Live TV and its guide, Movies and TV Shows, Settings, Channel groups and sign-in too. Sports keeps its own, and a film or series page keeps its artwork.
- **"On TV" channels you can pick for a game (#136).** In a game's panel, your channels that the TV listings name (Sky Sports Main Event and so on), the ones whose guide names the game, and the clubs' own channels (LFC TV, MUTV, Chelsea TV, or a Premier League group's channel for either team) are rows under "On TV", with your groups after them under "Your channels". Groups named for a big broadcaster ("UK | Sky Sports") are always looked through, up to 8, and Premier League groups beyond the first 10 no longer take the other groups' places. Channels in those groups whose guides there wasn't room to read are still offered when the listings name them or they're a club's channel, with "Nothing in the guide at kick-off".
- **Sky Sports and the other big channels always get looked at for games (#135).** The sports guide reads at most 150 channels from 20 groups. A lot of Premier League or chosen groups' channels used to fill every place, so "UK | Sky Sports" was never read and its channels never came up for a game, even with the game in their guide. Now 50 places are kept for the big broadcasters' channels and 10 groups for groups that aren't Premier League ones. A channel the TV listings name also matches when anything follows a quality or country tag after its name.
- **Films and episodes use Live TV's overlay (#135).** The film player's panel now has Live TV's layout: poster, title with FILM, EPISODE or CATCH-UP and its quality, the episode or details and Playing or Paused along the top, the clock and when it ends on the right; along the bottom, the progress bar, round buttons with their name above the highlighted one (Play/Pause, Skip intro, Sleep timer), a divider, then Audio and Subtitles pills, and the key hints. The back arrow and WIPTV line are gone. Both players now use the moon for the sleep timer.
- **A game's channel list: suggestions first, then your groups (#134).** The channels the app suggests for a game (showing it, on TV for it, a team's channel, football on at kick-off) now come first, and the rest of your chosen groups' channels follow underneath. The channel you picked before goes to the top of whichever set it's in, rather than above everything.
- **OK on the player buttons acts when it's let go (#133).** On Live TV's buttons and the film player's, OK now acts on release rather than press. Before, the panel or channel list a button opened got the same press's release and picked its first entry at once, so Channels and Sleep timer only flashed open.
- **Home's Premier League row in the bigger style (#133).** Home's game cards are now the Sports page's bigger cards (larger badges, names and score, no channel line, the green LIVE pill), 440 dp wide so two fill the screen; the row still scrolls sideways to further games and All fixtures, which is the same height. On both, each team's badge now sits centred over its name, which stays on one line (a little smaller when long), so a name like Bournemouth no longer breaks in two.
- **Home's game panels scroll (#132).** The channel lists in the panels opened from Home's Premier League row didn't scroll as Down moved past the bottom: Home tells everything on it not to scroll with focus (it glides by section itself), and the panel, being a dialog opened from Home, took that on. The side panel now puts the ordinary scrolling back (`JustInView`). This, not lost focus, was what #129 was after; its fallback stays as a safety net.
- **Sports page on one page (#131).** Each day's games are bigger scoreboard cards, two to a row across the page, so nothing scrolls sideways: Down goes to the next row, and a row arriving in focus glides to the top with the day's heading over its first row. The cards have larger badges, names and score, and no channel line (OK opens the list of channels anyway). A game in play has a green LIVE pill at the top left and a green minute (`WiptvColors.liveGame`), on Home's Premier League row and in the score centre too; Live TV's own LIVE badge stays red.
- **Saved catalogue and posters (#130).** Movies' and TV Shows' categories and each category's titles are saved on the TV (`SavedCatalog`, in the app's cache folder under a hash of the account; no password or stream address), so Movies, TV Shows and My Page's category rows show straight away, even just after switching on. A saved copy older than three hours is still shown and checked with the provider quietly; new titles replace it when they arrive, and if the provider can't be reached the saved copy stays without an error. Posters are kept on the TV whatever the provider's server says about caching (`PlayerApp` sets Coil's loader).
- **Sports panels keep the highlight (#129).** A game's channel list (and the panel for a game not on yet) could lose its highlight when the list redrew as your channels' guides finished loading, leaving Up and Down doing nothing. The side panel now notices when nothing in it is highlighted and puts the highlight back on the first channel (or Close).
- **Live TV full screen controls (#128).** The bottom info bar gave way to an overlay after Wayne's mockup: along the top, the channel's logo in a soft box, "number Name" with a red LIVE badge (`WiptvColors.live`), its quality badges (the name's FHD and the picture's actual 1080p) and catch-up, what's on with its times and two lines about it, and the clock with the group and position under it; along the bottom, the programme's start and end either side of the progress bar (a white knob at now, "Next" above it), then 40 dp round buttons (↺ Play from start on catch-up channels only, Channels, Guide, Sport, Sleep timer) the player's way (white with a dark symbol when highlighted, the name in a small glass pill above it), a divider, and Audio and "Subtitles Off/On" pills. OK brings the buttons (Left and Right move, OK uses one, Up, Down or Back leave them); with none highlighted, Up and Down still change channel and Left opens the channel list. It hides after 4 seconds, 8 on the buttons. Play from start plays what's on from its beginning as catch-up over the screen, then back to live. Guide leaves full screen for the full guide on the channel. Sport opens the score centre down the right, the picture undimmed; a game plays its saved channel or opens its channel list, and the channel plays here. Sleep timer uses the film player's panel without "End of"; when it runs out the stream stops ("Stopped by the sleep timer. OK to watch again"), and leaving full screen turns it off. Pause, volume, record, cast and quality from the mockup were left out.
- **Sports score centre (#127).** The match details box beside the mini player is now a score centre: today's games in kick-off order as "● 35'  Home [badge] 1 : 0 [badge] Away" (FT when finished, the kick-off time before), or the coming fixtures with their day when there are no games today. It scrolls; OK on a game does what its card does and Menu (≡) opens its channel list. The focused card's game is lit and scrolled to; the one playing is marked ▶. A channel tried from the list is now saved as the match's own only once you go full screen on it.
- **Sports mini player (#118).** The Sports page's title line gave way to a 176 dp-high row: a 16:9 mini player (black, the card radius, a faint edge; a 2 dp white outline when focused, with "OK full screen" beside the channel name along the bottom) and a Sheet-glass details panel for the focused match (or the one playing). The mini player and full screen share one `LivePlayer`, so there's only ever one stream; full screen shows the match and channel for four seconds (again on OK), and Back returns to the page. Leaving Sports stops the stream.
- **Scoreboard match cards and a pitch background (#117).** Match cards are 400 × 128 dp, after the scoreboard style Wayne picked: the badge (LIVE, FULL TIME, or TODAY on Home) at the top left and "Premier League" centred; home name, badge, score (24 sp) with the minute under it in the live colour (or the kick-off time), away badge and name; each team's badge at 10% opacity, 150 dp, half off its edge; the channel centred along the bottom. The card is 90% opaque. The Sports page's background is `Modifier.wiptvPitch()`: floodlight glows in the top corners, dark grass (`pitchFar` to `pitchNear`) with widening mowing stripes, faint touchline, halfway line and centre circle, darkened top and bottom, and the grain. Drawn, not a photo.
- **Categories panel slides in from the left (#116).** The Filter and sort pill is gone. Left from a poster in the first column slides the 340 dp panel in from the left edge (220 ms): Sort by at the top, then the categories, then Edit categories. OK chooses and slides it away; Back or Right closes it. A quiet "◀ Categories and sort" note sits where the pill was, and a Categories button appears when there are no posters to press Left from.
- **Player panel (#102).** Films, episodes and catch-up use a new panel in place of `PlaybackPanel`: a back circle, WIPTV and the clock at the top; at the bottom, over a gradient, the quality badge (4K, 1080p, 720p or SD, from the video) and MOVIES, TV SHOWS or CATCH-UP, the title (30 sp extra-bold), details and runtime, a round Play/Pause (42 dp) with "Playing · ends at …", round 36 dp buttons for Audio, Subtitles, Skip intro (episodes only) and Sleep timer, then the progress bar with a knob, the time gone and the time left, and remote hints. Up moves to the buttons, Left and Right between them, Down back to the bar; on the bar Left and Right seek −10 s and +30 s. Icons are drawn in code (no new dependency). Live TV keeps `PlaybackPanel`.
- **Sleep timer (#102).** Off, 15, 30, 45, 60 or 90 minutes, or the end of this film or episode (which hides Play Next). In its last minute a reminder shows and any key turns it off; when it runs out the position is saved, playback pauses and the player closes. Films and episodes only for now.

- **Launcher hero like the player's (#79).** The launcher's featured Top 10 block is gone. Its home screen is laid out like the player's Movies and TV Shows: the header, then the focused card's title, details and synopsis (`HeroInfo` in `design/.../Hero.kt`, 470 × 144 dp, shared by both apps) over its artwork (`CinematicBackdrop`, 780 × 439 dp, top right), both fixed; the rows scroll below with the focused row at the top. Continue watching cards show "episode · Resume from … · time left", with the synopsis from TMDB; a starred channel shows its name and "Live TV · OK to watch". Top 10 this week is an ordinary row.
- **Leaving the launcher (#78).** Back on the home screen asks "Leave WIPTV?" on a small `Glass.Sheet` panel, Stay (primary, focused) and Leave.
- **More like this in the player (#77).** Player details pages end with a More like this row of similar titles from the provider, as on the launcher.
- **Catch-up badge (#76).** Channels that keep recordings show a small ⟲ badge beside their quality badge in the guide and full-screen lists.

- **Charcoal glass (version 0.2).** The palette above replaces the blue-grey one: background `#0B111B`, surfaces `#192332` and `#233041`, text `#F2F4F8` / `#AFB8C7` / `#8793A5`, accent `#DCE7FA`. Glass edges and washes are fainter. Primary actions now rest on the pale fill (the old rule was "only the focused action is light"); focus still adds the outline (#67).
- **Launcher header (#68).** The top navigation is one glass capsule (`NavCapsule` in the design module), in this order: TV Shows · Movies · Live TV · Apps · search icon · dice icon (Surprise me), each focusable on its own, with no separators. Focus is a subtle pale wash inside the capsule (18%) with brighter text; the current destination (TV Shows or Movies) keeps bright text and its underline. Live TV opens the player's Live TV; Apps opens the tray; the icons (20 dp, labelled "Search" and "Surprise me" for accessibility) are actions and never stay selected. At the top right, weather icon and temperature, the clock and the build sit in one 30 dp status pill with faint dividers; only the build part takes focus. The condition words and the place and forecast line are gone.
- **Sign-in and account (#77, design stage 4 part 2).** Sign-in is a `Glass.Sheet` panel in the middle of the screen with the wordmark top left: fields are dark slate boxes with a 12% edge that lift to the raised slate with the pale 2 dp outline when focused (no growing); the typing screen's box is the raised slate with the pale outline. The account screen has the wordmark, "Your account", and its details on the same sheet. Both use the shared type styles and colour tokens. The update pill is unchanged (already glass).
- **Playback overlays (#75, design stage 4 part 1).** Live TV's info bar and the film, episode and catch-up progress bar share one floating panel (`PlaybackPanel` in `design/.../Playback.kt`): `Glass.OverVideo` slate, 24 dp in from the edges, 24 dp corners. Live: number and logo, name with ★ and quality badge, now (times and title) with a progress bar for the programme, next, the clock, and a quiet line of remote hints (`KeyHints`). Films: title (❚❚ when paused) and the time it ends, episode, progress, position · hints · length. The Loading and error messages sit on the same glass.
- **One list row and one Continue watching card (#74).** `ListRow` (`design/.../Rows.kt`) is the only list row: no box at rest, the #233041 fill and a slim pale bar on the left on focus, no outline, an optional hairline, a faint wash for the selected row. The guide, episodes, the schedule, the full-screen channel and group lists (which lose their white outline) and the launcher's app menu use it. Continue watching in the player now uses the launcher's card (`ContinueCard` in `Posters.kt`): 144 × 216 dp portrait, widening to 384 dp landscape after the 180 ms rest, progress along the bottom, title and "episode · time left · OK to resume" underneath. This replaces the player's wide 236 × 133 dp cards (#37, #46).
- **Shared posters and rows (#73).** The poster card, the placeholder, the titled row (`SectionRow`), row emphasis (the focused row bright, others softer with a 14% dark wash) and the expanding card (`rememberWideCard`: rest 180 ms, widen 126 → 336 dp to the backdrop, or the poster on a soft wash of itself) live in `design/.../Posters.kt`. The launcher's rows and the player's Movies and TV Shows rows both use them, so the player's posters now widen and its rows dim like the launcher's.
- **No more widening cards (#114).** At Wayne's request the expanding card is gone in both apps: posters, the launcher's channel cards and Continue watching stay their normal size and grow slightly when focused (posters 1.04, Continue watching 1.05, tv-material's own smooth scale). The launcher's channel cards no longer show now and next inside the card; the hero at the top still does. This replaces the widening in #73, #74 and #91–#93.
- **One header for both apps (#69).** The player's header is now the launcher's (`WiptvHeader` in the design module): greeting, the status pill (weather, clock, build) and the navigation capsule, in the same place, so opening one app from the other looks like changing tab. In the player, TV Shows is its Series, Movies its Movies and Live TV its Live TV (the current one keeps the underline); Apps and search hand back to the launcher with the Apps tray or search open (the player closes); the dice opens a random film or series from the provider's list on its details page. The apps open each other without a slide animation. The header is taller than the player's old one line, so Live TV and the catalogues show a little less below it.
- **Launcher Apps tray (#67).** "Your apps" is no longer a row on the home screen. Apps sits in the top navigation after Surprise me; OK on it (not focus) opens a tray floating 24 dp above the bottom of the screen: 24 dp padding and corner radius, `Glass.Tray` slate with a faint edge and a soft shadow, "Your apps" (20 sp) at the top left and "Back to close" with a circled back arrow at the top right, one scrolling row of 16:9 app tiles sized so about six fit across (about 131 × 74 dp on the 960 × 540 grid, never larger than 156 × 88) with names centred underneath, as in Wayne's mockup, then the quick settings and Edit apps. The home screen dims behind a 25% black scrim (no blur) and keeps its scroll position. Focus opens on the last app you were on (or the first) and can't leave the tray; holding OK opens the app's menu (hide, move); Back closes it and puts focus back on Apps. It slides and fades in over 200 ms. Home focus starts on the first card (since #79).

- **Quiet glass.** A lighter `Glass.Quiet` recipe (45% tint, faint edge) for side panels on a plain background, such as the Live TV categories, after Wayne found the panels too blue (#35).
- **Guide rows.** No programme boxes or fills: programmes sit on the row, with a very faint line where each starts and an 8% hairline between rows. Focus is a soft #30405A fill across the whole row and a 3 × 24 dp #DDE8FF bar at its left edge, with no outline, glow or scaling. The playing channel keeps its green ▶ (no bar); favourites an amber ★. The now line runs behind programme text, and only one programme shows per time slot (#35, #43, #44).
- **Quality badges.** A reliable trailing quality tag ("Sky Sports News | FHD |") shows as the name plus a small FHD/HD/SD badge, in the guide, the preview panel and full-screen lists; ambiguous names are left alone (#43, #51).
- **Channel column** 248 dp (was 196 dp) so names fit (#35).
- **Posters** 126 × 189 dp, about six across with the next peeking in, at Wayne's request (the spec started at 104 × 156 dp, about seven) (#37).
- **Continue watching** uses wide cards with the episode still or backdrop and progress, one row however many there are. The focused card's title, resume point and time left show once in the hero, over the title's artwork (from the catalogue when the card has none); the card itself says "OK to resume" (#37, refined in #46).
- **Hero details for films.** Films' rows rarely carry a synopsis or backdrop, so after focus rests on a film for 0.7 s its details are fetched once and cached. This is not a request per key press (#37).
- **Details actions.** Only the focused action is light. At rest Play/Resume has a brighter wash; other actions are quiet glass (#38).
- **More info** panel for the full synopsis, cast and director, since the header keeps the synopsis to three lines (#38). Dark slate (`Glass.Sheet`, #202B32), about 42% wide, as tall as its text and scrolling when long (#46).
- **Episode rows** take the Live TV guide's focus: a soft #30405A fill and a short #DDE8FF bar on the left, with no outline or scaling. The details page settles a newly focused row near the top, so the header scrolls away and about five episodes show (#46).
- **Years in names.** A trailing "(1987)" that matches the year in the details line is left off the displayed name; bare numbers ("Blade Runner 2049") are never touched (#46).
- **Episode titles** shown cleaned ("1 · The Stolen Eagle"); the provider's title is kept unchanged in the data (#39).
- **Start section.** The player accepts a `section` extra (LIVE, MOVIES or SERIES); the default launch destination is unchanged (#36).
- **Details header on the way up.** Landing on the buttons or season tabs near the top of a details page scrolls the whole header back on screen in one movement (#55, #64).
- **Full guide and catch-up.** Right on a Live TV channel opens the full guide (`GuideGrid`, #86; it replaced #66's single-channel schedule panel): the categories panel steps aside and, under the preview, the category's channels run down the left with their programmes across, 24 hours back to 24 ahead (150 minutes on screen, the day at the top left). One programme has focus: the raised fill with a 2 dp pale outline, plus the short bar by its channel. Left and Right move through the day, Up and Down change channel at the same time of day, Up from the top row goes to the preview. The panel by the preview describes the highlighted programme and what OK does. OK on now watches it in the preview (again for full screen); OK on an earlier programme marked ⟲ replays it from the start through the provider's timeshift address, in the film player without saving a position, and the live preview stops while it plays. Menu (≡) toggles the favourite. Back returns to Live TV on the channel it was opened from.
- **My List shared with the launcher.** The player's My List is the one list for both apps: the launcher adds and removes titles the provider has through `CatalogProvider`, and the player re-reads it when it comes back to the front (#64).
