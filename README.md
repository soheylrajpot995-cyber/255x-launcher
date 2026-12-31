# 2.55x Launcher 0.14

## Status
**Not yet built into an APK or run on a phone.** No full Android SDK was available where it was written.

Checked:
- The app and unit test sources compile with Kotlin 2.2.20 against the Android 36 library, using the Compose
  compiler plugin for Compose's calling rules. Compose and AndroidX were replaced by hand-written stand-ins, so
  a wrong assumption about one of those signatures would only show up in the real build.
- A second compile against the Android 8 (API 26) library was used to review newer Android calls for version guards.
- 74 unit tests pass.
- Saved-data loading, migration and backup round trip ran against a fake settings store.
- Resources and manifest link with `aapt2` (against API 23).

Not checked: the Gradle build and dependency download, the APK, the device tests, and everything on screen.

## Build
Android Studio (JDK 17, SDK 36), or `sh ./gradlew test assembleDebug`. Without Android Studio, push this folder
to a GitHub repository as its root, including `.github`; the workflow builds it and keeps the APK as an artifact.

## Implemented in 0.14 (written, not run)
- **Gestures in every mode:** each mode has its own set. Gestures can open a home folder, including
  Productivity folders.
- **Own lists:** favorites and hidden apps are shared unless a mode is given its own, which starts as a copy.
- **Previews:** the mode's real screen over its chosen background.
- **Productivity:** Edit and Done; drag to reorder sections or drop them on a page name; half or full width;
  drag to set height; task editing, clear completed and undo; notes keep their draft and save on Back.
- **Minimal:** drag favorites into order; A to Z bar headings for non-Latin names.
- **Backup:** optional zip with imported wallpapers and custom icon pictures; list of what is included and left
  out; version and checksum validation; rollback copy, selective restore and undo.
- **Settings:** search, per-section reset with confirmation, explanations when a permission is refused.
- **Motion:** turning Android's animations off also turns the launcher's off.

## Partial
- Productivity and Minimal scroll, so they offer no swipe up and no vertical swipes on rows. Row swipes are only
  in Minimal. Background hold and double tap work on empty space.
- Outside Classic Mode, gestures that open the drawer or a drawer folder show a list page.
- Own lists cover favorites and hidden apps only. Drawer folders and icon settings stay shared.
- Sections resize to half or full width and by height, not to any width.
- Mode previews block touches.

## Not included
- No news source. The activity feed uses only your tasks, notes and newly installed apps.
- Widgets are not backed up. Add them again on a new device; Android may ask you to allow or set up each one.

## Permissions
| Permission | Used for | If refused or off |
|---|---|---|
| Calendar (read), optional | Upcoming events | The section says so and links to app settings |
| Notification access, optional | Dots and numbers | No indicators. Only app name and count are used; contents are not stored |
| Usage access, optional | Often used apps, usage sorting | Those lists stay empty and the app explains why |
| Accessibility, optional | System gesture actions | Those actions ask for access |
| Set wallpaper, request uninstall | As in 0.13 | Granted at install |

## Other limits
- Backups are not encrypted. Archives are limited to 20 MB per picture, 100 MB in all.
- A to Z headings for non-Latin scripts depend on the device's language data.
- Per-mode "own wallpaper" is drawn inside the launcher; Android's wallpaper is unchanged.

## Upgrading
Install over 0.13; don't uninstall. The upgrade only adds settings and keeps a copy of the home layout
(`layout_backup_0_13`). 0.14 still reads 0.13 backup files. 0.13 cannot read 0.14 backups. An APK built on a
different machine or CI run may be signed with a different debug key, and Android will refuse to install it over
the old one; keep one signing key if you want to keep your data.

## Check first on a device
1. Update over 0.13: mode, favorites, hidden apps, layouts, folders, tasks and notes are intact.
2. In each mode, try every assigned gesture, then scroll, tap and long press as usual.
3. Productivity: drag, move to another page, resize (also after switching width), Done, restart.
4. Make a zip backup with pictures, change things, restore, then undo. Try a damaged file.
5. Refuse calendar and notification access; turn Android animations off.

# Earlier versions
# Version 0.13

## Status at the time
**The app has never been compiled or run**, in this version or any earlier one. There is no Android SDK where it
was written. The logic with no Android dependency compiles with Kotlin 2.0.21 and passes 63 unit tests. A compile
pass without the Android libraries found no syntax errors but cannot check types or Android APIs. Expect
compile errors on the first build.

## Build
Android Studio (JDK 17, SDK 36), or `sh ./gradlew test assembleDebug`. Without Android Studio, push this folder
to a GitHub repository as its root, including `.github`; the workflow builds it and keeps the APK as an artifact.

## New in 0.13 (written, not run)
- **Modes:** Classic, Productivity and Minimal, each with its own saved setup; preview, switch and return.
- **Productivity:** up to 5 pages of sections (clock, search, favorites, shortcuts and folders, often used,
  calendar, tasks, notes, activity feed, widgets), a dock, themes, accent, background.
- **Minimal:** one list with favorites, often used apps, A to Z bar, sorting, sizes, font, colors, clock,
  widgets, one-handed start position.
- **Search:** apps, package names, favorites, home shortcuts, folders, tabs, categories, settings and actions;
  highlighting, ranking, source filters, recent searches, arrow keys and Enter.
- **Indicators:** dots or numbers, size, position, color, per app, separate dock settings.
- **Animations:** speed, intensity, styles for folders, drawer, search and mode changes, page effects,
  touch effect, reduced motion, off.
- **Backup:** pick groups, save a file, preview it, restore chosen groups, undo the last restore.

## Changes for people updating
- The old list home screen (Classic Mode off) is now Minimal Mode. Favorites, hidden apps, clock and date
  choices carry over.
- The search gesture now opens the new search. Search settings can switch it back to drawer search.
- Settings are grouped into new pages.

## Permissions
| Permission | Used for | When |
|---|---|---|
| Calendar (read) | Upcoming events | When you tap Allow on the events section |
| Notification access | Dots and numbers | Turned on by you in Android settings. Android grants the power to read notifications; the app reads only app name and count |
| Usage access | Often used apps, usage sorting | Turned on by you in Android settings |
| Accessibility | System gesture actions | Turned on by you in Android settings |
| Set wallpaper, request uninstall | As in 0.12 | Granted at install |

## Known limits
- No news source. The activity feed is built from your own tasks, notes and newly installed apps.
- Favorites, hidden apps, drawer folders and icon settings are shared by all modes.
- Gestures apply to the Classic home screen only.
- Each mode's "own wallpaper" is a built-in or imported picture drawn inside the launcher; Android's wallpaper
  is shared and unchanged.
- Mode widgets stack vertically and can be resized in height only.
- Indicators cover the current user profile. Numbers are waiting notifications, not an app's unread count.
- Mode previews block touches and use a dark backdrop instead of the Android wallpaper.
- Backups are unencrypted and leave out gallery pictures, imported wallpapers, search history and widgets.
- Animation settings do not change Android's own app-opening transition or dialog animations.

## Upgrading
Install over 0.12; don't uninstall. The upgrade adds the mode settings and keeps a copy of the home layout
(`layout_backup_0_12`). Existing values are not removed.

## Check first on a device
1. Update over 0.12: the right mode is selected and favorites, hidden apps, layout and folders are intact.
2. Switch through all modes and back; change each and confirm the others are unchanged.
3. Add a widget in each mode, restart, and confirm all remain.
4. Calendar with permission allowed and denied; indicators with access on and off.
5. Export, change things, restore, then undo.

# Version 0.12

## Status at the time
The Android app has **not been compiled or run**, including everything from 0.11. The parts with no Android
dependency compile with Kotlin 2.0.21 and pass 49 unit tests. Screens, touch handling, icon drawing,
wallpaper calls and storage are untested. Expect compile errors and bugs on the first build.

## Build
- Android Studio (JDK 17, SDK 36): open this folder and sync, or run `sh ./gradlew test assembleDebug`.
- Without Android Studio: push this folder to a GitHub repository (this folder as the repository root).
  The included workflow builds it; download the APK from the run's artifacts, or read the errors in its log.

## 0.12: done (written, not compiled as an app)
- Gestures: home screen, dock icons, app icons and folders, each configurable, with reset, warnings and a
  try-it area. Assignments can open the drawer, search, settings, wallpaper, edit mode, an app or a drawer
  folder, plus notifications, quick settings, recent apps and lock screen through an accessibility service.
- Wallpaper: gallery import, system picker, 23 built-in (16 original images made for this app, 7 color and
  gradient presets), custom solid colors and gradients, favorites, preview, home/lock/both, fit modes with
  zoom and position, page scrolling, live wallpaper list and system preview.
- Home and dock appearance pages with a preview.
- Folders: drag to reorder, drop onto "Take out" or another folder, drag drawer apps onto a folder, paged
  contents, columns, color, opacity, corner radius, symbol and animation speed.
- Icons: photo orientation on old Android, second hand for clock icons, 50-150% scale, background opacity,
  shape preview, original comparison, refresh, broken-image recovery.

## Changes you will notice
- The home screen now shows the wallpaper through 35% dimming with light text. Adjust it under
  Home screen appearance.
- The page row's buttons are now one "Edit" button (pages, widgets, appearance, wallpaper).

## Limits of this version
- Gestures work on the Classic Mode home screen only. Icon gestures apply to home-screen icons, not drawer icons.
- Productivity Mode and Minimal Mode don't exist yet, so they aren't offered as actions.
- The folder action opens drawer folders; home folders can't be targeted.
- A sideways swipe runs only when there is no page to move to in that direction.
- System actions need the accessibility service (lock needs Android 9). Sideloaded installs may first need
  "Allow restricted settings". Google Play restricts accessibility use, so review its policy before publishing.
- An app dragged out of a home folder goes to the first free space, not a spot you choose.
- Wallpaper scrolling and lock-screen behavior depend on the device. Apply again after changing the scroll mode.
- Wallpaper previews show the first home page; widgets appear as labelled boxes.
- Second hands need an icon pack with a compatible clock.

## Upgrading
A schema number is now stored. Upgrading copies the home label setting, keeps a backup of the home layout
(`layout_backup_0_11`), and reads 0.11 folders and settings unchanged. Install over 0.11; don't uninstall.

## Not started
Advanced animations, notification badges and dots, Productivity Mode, Minimal Mode, unified search,
advanced settings, backup and restore.

## Check first on a device
1. Update over 0.11: layout, folders, widgets, favorites and drawer data are still there.
2. Tap, hold and drag icons; swipe pages; then assign gestures and repeat.
3. Drag inside, out of and between folders.
4. Apply a wallpaper to home, lock and both, with each scroll mode.
5. Enable the accessibility service and try each system action.

# Earlier versions
# Version 0.11

## Status at the time
The Android app has **not been compiled or run**. The parts with no Android dependency (models, migration,
sorting, search, appfilter parsing, layout) compile with Kotlin 2.0.21 and pass 37 unit tests. Everything
else (screens, gestures, icon rendering, storage) is untested. Expect compile errors and bugs on first build.

## Build
Open this folder in Android Studio (JDK 17, Android SDK 36) and sync, or run `./gradlew test assembleDebug`
(on macOS or Linux, run `chmod +x gradlew` first if needed). The wrapper scripts and JAR were generated by
Gradle 8.14.3 and download Gradle 8.13. APK: app/build/outputs/apk/debug/app-debug.apk.

The app drawer is part of **Classic Mode** (turn it on in Settings). Icon features apply everywhere.

## 0.11: done (written, not compiled as an app)
- "Original app icon" now bypasses the icon pack. Four icon states: follow pack, original, pack icon,
  gallery image. A broken choice falls back to the original icon.
- Categories and tabs are separate records with their own ids. Tabs: create, rename, delete, symbol,
  reorder, hide, default, several categories each, All on/off, text/symbol style, pills, scrolling.
- Drawer folders: create, rename, delete, add, remove, reorder (arrows), symbol, color, shape, columns,
  animation, search, tab and category placement; popup, expanded (inline), grid (bottom panel), full screen.
- Sorting: A-Z, Z-A, newest, most used, recently used, custom order with long-press drag.
- Drawer appearance: grid, sizes, spacing, label style, theme, color, opacity, corners, dim, blur, animations.
- Search: names, packages, categories, folders, tabs; chips, highlighting, history, hidden-app option,
  this tab or all apps.
- Icon packs: appfilter.xml, drawable.xml, iconback/iconmask/iconupon/scale, preview and compare screen.
- Dynamic calendar and clock icons for packs that declare them.
- Icon shapes, custom mask, size, padding, background, Android 13 monochrome icons.
- Separate settings pages. Gradle wrapper. Usage access is requested only when you choose a usage sort.

## Limits of this version
- Drawer labels, colors and grid settings affect the drawer, not the home screen.
- Icon size in Icon appearance only shrinks (60-100%). The drawer has its own icon size.
- Animations play on opening only. Blur varies by device and may not blur the wallpaper.
- Clock icons move hour and minute hands; the second hand is still.
- "Most used" counts app opens over the last 7 days, as far back as Android keeps them.
- Choosing a shape also reshapes icon pack artwork. Themed icons with the System shape are circles.
- Folder apps are reordered with arrows, not drag. Search results are not drag-sortable.
- Gallery images are not cropped; photo orientation is not corrected below Android 9.
- Current user profile only. Hiding an app does not lock or protect it.

## Data migration from 0.10
Each v0.10 category becomes a category plus a tab of the same name. Drawer layout preferences and icon
choices are read as before. The old "categories" value is left in storage. Favorites, hidden apps,
home layouts and widgets use the same keys as 0.10.

## Not started
Advanced gestures, wallpaper management, theme customization, advanced animations, notification
indicators, Productivity Mode, Minimal Mode, unified search, full settings, backup and restore,
advanced settings.

## Check first on a device
1. Update over 0.10 (do not uninstall): categories, tabs, favorites, layout and widgets are still there.
2. Set "Original app icon" with a pack applied.
3. Drag to reorder in each drawer layout, then restart.
4. Apply a pack, update it, uninstall it.
5. Pick a gallery icon, restart, delete the image.

# Earlier versions
## Stage 1 (written, untested)
Default-home status and request, app list with package updates, launching, clock and date, favorites with
reordering, search, A-Z rail, hide and restore, app menu, settings, light and dark.

## Changes in 0.3 (not compiled, not run)
- Saved favorites and hidden apps are removed only on a reported uninstall, not on every load.
- Accented names sort into the right A-Z section.
- "Move up" skips favorites that aren't on screen.
- Back leaves the app when it isn't the default launcher.
- The default-home button opens system settings if the role prompt was already tried.
- No Uninstall item for system apps. A-Z rail hidden while searching. Settings scroll.
- Package watching moved into Repository. Added Gradle wrapper properties (no wrapper JAR).

## Device checklist
1. Set as default, press Home from another app, restart the phone.
2. Install, update and uninstall an app; check list and favorites.
3. Open, search, A-Z, favorite, reorder, hide, restore, app info.
4. Change each setting and restart the launcher.

## 0.4: Classic Mode (not compiled, not run)
Turn on in Settings. Swipe between pages. Long-press an empty cell to add an app; long-press an icon to
move or remove it (tap the destination; this also works across pages and the dock). Grid 3-7 x 3-8,
dock 0-7. Not done: drag and drop, page reordering.

## 0.5: drag and drop, folders (not compiled, not run)
Long-press and drag to move; hold at a screen edge to change page. Drop on the middle of an icon to make
a folder, on its edge to swap. Long-press and release to remove. Folders: popup, rename, add, reorder,
take out, delete; allowed in the dock. Grid 3-12. 0.4 layouts are migrated.

Classic Mode gaps: page overview, reordering, default page, infinite scroll, spacing and icon size,
dock styling, edit panel, other folder styles and appearance, settings screens.

## 0.6 (not compiled, not run)
Fixed the missing Layout.fits() (0.5 could not compile). One gesture handler for tap, hold and drag.
Damaged layout lines are skipped, with the original kept as layout_backup. Page overview: thumbnails,
add, reorder (arrows), home page, remove with relocation. Still no drag reordering of pages,
infinite scroll or indicator options.

## 0.7: Android widgets (not compiled, not run)
AppWidgetHost with system bind and configure flows, grouped picker, multi-cell placement without overlap,
move (Edit widgets, then drag), resize (steppers), remove, restore after restart. Classic Mode only.
Widgets from other profiles are not offered. No drag resize handles. Provider resize limits are not yet
enforced. Widgets must be re-added after reinstalling the launcher.

## 0.8 (not compiled, not run)
Fixed saved-layout cleanup running for other profiles. Widget resize limits enforced; widget id deleted
on removal. Icon packs (appfilter.xml; ADW, Nova, Apex, GO theme intents) and per-app icon choice.
Not done: iconback/mask/upon, calendar/clock dynamic icons, gallery images, shapes, pack preview.
The advanced app drawer, categories, drawer folders and new search features are not built.

## 0.9: app drawer (not compiled, not run)
In Classic Mode, Apps or swipe up opens it. Grid, paged, list and compact layouts; A-Z, Z-A, newest;
columns, rows, icon size; automatic category tabs; search by name, package or category.
Not done: usage-based and manual sorting, custom categories and tabs, drawer folders, background options,
search history, icon pack mask/overlay, dynamic icons, pack preview, gallery icons, icon shapes,
separate settings pages.

## 0.10 (not compiled, not run)
Fixed: a bad custom icon could remove an app from the list; it now falls back to the original.
Custom categories as drawer tabs (drawer > Tabs): create, rename, reorder, delete, multi-app assignment,
searchable by name. Category icons and separate tab/category models are not done.

