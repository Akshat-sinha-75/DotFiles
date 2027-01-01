# Dot Files — Complete Product, Design & Engineering Plan

> **Working Name:** Dot Files  
> **Platform:** Android (Min SDK 26 / Android 8.0 · Target SDK 35 / Android 15)  
> **Stack:** Kotlin · Jetpack Compose · Material 3 (heavily customized) · Coroutines/Flow · Hilt · Room · DataStore · Coil 3 · WorkManager  
> **Disclaimer:** Personal project inspired by Nothing OS hardware/software aesthetics. Not affiliated with or endorsed by Nothing Technology Limited.

---

## 1. Design System & Visual Identity ("Nothing-Inspired")

The UI rejects gradients, drop shadows, heavy elevation, and colorful clutter. Depth is communicated strictly through **contrast, 1dp hairline borders, negative space, typography, and dot-matrix geometry**.

### 1.1 Color Tokens (`Color.kt`)
| Token | Hex | Usage |
| :--- | :--- | :--- |
| `PureBlack` | `#000000` | Primary OLED background, modal backdrops |
| `SurfaceElevated` | `#0D0D0D` | Cards, category tiles, bottom sheets, floating pill bars |
| `SurfacePressed` | `#1A1A1A` | Ripple/pressed state, selected row highlight |
| `OutlineHairline` | `#262626` | `1.dp` borders on tiles, pills, and dividers |
| `TextPrimary` | `#FFFFFF` | Headings, filenames, primary values |
| `TextSecondary` | `#8A8A8A` | Metadata (size, date, item count), inactive icons |
| `TextTertiary` | `#4D4D4D` | Empty/unfilled dots, disabled states |
| `AccentRed` | `#D71921` | **Used sparingly:** Destructive actions, >85% storage alert, active tab dot, selection badge |

### 1.2 Typography (`Type.kt`)
* **Display / Headings (`Doto`):** Screen titles (`FILES`, `STORAGE`, `TRASH`), section headers (`RECENT`, `CATEGORIES`), large numeric readouts (`64.2 GB`), and empty-state graphics.
* **UI / Body (`Space Grotesk`):** Filenames, folder names, button labels, dialog body text.
* **Technical / Metadata (`Space Mono`):** File sizes (`14.2 MB`), timestamps (`2027-01-01`), breadcrumb paths (`/storage/emulated/0/Download`), MIME types, and permissions.

### 1.3 Shapes & Motifs (`Shape.kt`)
* **Pills (`CircleShape`):** Primary CTAs (`BROWSE ALL STORAGE`), search bar, path breadcrumbs, filter chips, multi-select floating action bar.
* **Rounded Tiles (`20.dp`):** Category tiles, storage overview card, confirmation dialogs (all with `1.dp` `OutlineHairline` stroke, `0.dp` elevation).
* **Dot-Matrix Language:** Dotted dividers (`Canvas` drawn `2.dp` circles spaced `6.dp` apart), dotted storage usage bar, circular file-type avatars (`36.dp`–`40.dp` outlined circles).

---

## 2. Minimal Animations & Tactile Motion System

Every animation should feel **mechanical, crisp, and purposeful**—like pressing a tactile switch on hardware. Use `Spring.DampingRatioNoBouncy` or `Spring.DampingRatioLowBouncy` with `Spring.StiffnessMediumLow`, avoiding sluggish ease-in-out curves.

1. **Dotted Storage Bar Choreography:**
   * On Home load, dots illuminate sequentially from left to right (`30ms` stagger per dot) with a subtle scale pop (`0.6f -> 1.0f`).
   * **Interactive Breakdown:** Tapping the storage bar smoothly recolors the dots by category (e.g., White = Media, Grey = Docs/Other, Red = System/Apps, Dark = Free) with a crossfading legend pill underneath.
2. **Pull-to-Refresh Dot Wave:**
   * Instead of a standard Material spinner, pulling down reveals a horizontal row of 7 dots that ripple sequentially in a sine wave while refreshing directory contents.
3. **Shared-Element Tile Expansion (`SharedTransitionLayout`):**
   * Tapping `[ IMAGES ]` or `[ VIDEOS ]` expands the tile's `1.dp` border and Doto title smoothly into the destination screen header.
   * Tapping an image thumbnail expands it seamlessly into the built-in full-screen image viewer.
4. **Multi-Select Morph & Floating Pill:**
   * Long-pressing a file (or tapping its circular leading icon) morphs the circle outline into a solid `#D71921` or `#FFFFFF` dot with a crisp checkmark and a `HapticFeedbackType.LongPress` tick.
   * A bottom floating pill toolbar (`Copy · Move · Share · Zip · Delete`) slides up with spring physics.
5. **List Item Choreography (`animateItem()`):**
   * Re-sorting, renaming, or deleting items smoothly animates remaining rows into place.
   * Folder entry uses a fast `150ms` fade + `6.dp` vertical settle.
6. **Breadcrumb Pill Auto-Scroll:**
   * Navigating deeper appends a new pill to the horizontal breadcrumb trail and smoothly animates scroll to the end; tapping any parent pill pops the backstack cleanly.

---

## 3. Customizations (User-Configurable Settings)

Users can tailor the experience inside a clean, Nothing-styled **Settings** sheet/screen without breaking the aesthetic:

* **Accent Color Presets:**
  * `Nothing Red` (`#D71921` — default)
  * `Pure Monochrome` (`#FFFFFF`)
  * `Glyph Amber` (`#FFB800`)
  * `Terminal Green` (`#00E676`)
* **Dot-Matrix Controls:**
  * Storage bar resolution: `10 dots` (minimal) · `20 dots` (balanced) · `30 dots` (granular).
  * Dot geometry: `Circles` vs `Square Pixels`.
  * Subtle `Dot-Grid Canvas` background toggle on Home screen.
* **Typography & Density:**
  * Filename font: `Space Grotesk` (readable) vs `Space Mono` (technical).
  * Row density: `Comfortable` (`64.dp`) vs `Compact` (`48.dp`).
  * Toggle `Show file extensions` and `Show hidden dotfiles (.nomedia, .config)`.
* **Home Screen Layout:**
  * Toggle visibility of Recent Files / Categories / **Pinned Folders** (let users pin `/Download`, `/DCIM/Camera`, or `/Documents` directly to Home).
  * Default View Mode (`List` vs `Grid`) & Default Sort (`Name`, `Date`, `Size`, `Type`, `Folders First`).
* **Safety & Privacy:**
  * **Trash Bin Retention:** `7 days`, `14 days`, `30 days`, or `Off (Permanent Delete)`.
  * `Confirm before delete` toggle (on by default).
  * Optional **Biometric / Device PIN Lock** for Trash Bin or a Private "Hidden" folder view.

---

## 4. Complete Feature Roadmap

### Phase 1 — Foundation & Theme (V1 Setup)
* [ ] Initialize Android Studio project (Kotlin DSL `build.gradle.kts`, Compose BOM, Hilt, DataStore, Coil 3).
* [ ] Bundle `Doto`, `Space Grotesk`, and `Space Mono` fonts in `res/font/`.
* [ ] Build `DotFilesTheme` + core reusable components: `DotButton` (pill), `DotCard` (1dp outlined tile), `DotDivider`, `DotProgressBar`, `DotDialog`.
* [ ] Implement permission gate screen for `MANAGE_EXTERNAL_STORAGE` (Android 11+) and `READ/WRITE_EXTERNAL_STORAGE` (Android 8–10), with clear status indicator and one-tap Settings intent.

### Phase 2 — Home Screen (V1 Core)
* [ ] **Storage Overview:** Query `StorageStatsManager` / `StatFs` for total, used, and free space; render interactive dotted bar + `used / total` in `Space Mono`.
* [ ] **Category Tiles (2x2 Grid):** Images, Videos, Documents, Audio — queried asynchronously via `MediaStore` showing item count and total size per category.
* [ ] **Recent Files:** Latest modified files across storage (excluding hidden/cache paths) with circular type icon or Coil thumbnail, filename, and size.
* [ ] **Pinned Folders (Optional quick-row):** Horizontal pill strip for quick jumps (e.g., `Downloads`, `Screenshots`).
* [ ] **`BROWSE ALL STORAGE` Pill CTA:** Launches the full directory browser at `/storage/emulated/0`.

### Phase 3 — Folder Browser & File Viewing (V1 Core)
* [ ] **Directory Engine:** Fast listing via `java.io.File` on `Dispatchers.IO`, preserving scroll position per path in the navigation backstack.
* [ ] **Breadcrumb Navigation:** Horizontal scrollable pill path; back button walks up the folder tree before returning Home.
* [ ] **Open in Other Apps:** Configure `FileProvider` in `AndroidManifest.xml` + `res/xml/file_paths.xml`; resolve MIME types via `MimeTypeMap` + fallback heuristics; launch `Intent.ACTION_VIEW` wrapped in `Intent.createChooser`.
* [ ] **Category & Recent Views:** Dedicated filtered lists when tapping Category tiles or "See all" on Recent.

### Phase 4 — Safe File Operations (V1 Core)
* [ ] **Bottom Sheet / Context Menu:** Open, Info (path, size, modified, permissions, checksum), Rename, Copy To, Move To, Delete.
* [ ] **Destination Picker:** Minimalist modal folder browser ("Choose destination" + "Create Folder" pill) for Copy/Move.
* [ ] **Atomic & Safe Execution:**
  * Copy writes to `<dest>/.dot_tmp_<name>` first and renames atomically upon completion so cancelled/failed copies never leave corrupt files.
  * Move attempts fast `File.renameTo()` on the same filesystem; falls back to Copy + Verify size + Delete original across volumes.
  * **Conflict Resolution Dialog:** `Replace`, `Keep Both` (auto-append ` (1)`), or `Skip` (+ `Apply to all` for batches).
  * **Delete Confirmation:** Outlined modal showing item name/count and `#D71921` red confirm pill.

### Phase 5 — Power Features & Polish (V2)
* [ ] **Instant Search:** Debounced (`250ms`) search bar at top (`(⌕)`). Combines fast `MediaStore` query for media/docs with background recursive walk for the current folder, plus type filter pills.
* [ ] **Sort & View Switcher:** Sort by Name, Date, Size, Type (Asc/Desc, Folders first); toggle List vs 3-column Grid (with Coil thumbnails for media).
* [ ] **Multi-Select Mode:** Select All, Invert, and floating pill action bar for batch Copy, Move, Delete, Share, and Zip.
* [ ] **Dot Trash Bin:**
  * Soft-deletes move files into app-private or hidden `.dot_trash/<uuid>` alongside a Room DB record (`originalPath`, `deletedAt`, `size`, `mimeType`).
  * One-tap **Restore** returns file to original path (handling conflicts if folder was deleted/recreated).
  * `WorkManager` periodic job auto-purges expired trash items.
* [ ] **Share & Archive:**
  * Multi-file `ACTION_SEND_MULTIPLE` via `FileProvider`.
  * **Zip & Unzip:** `java.util.zip` streaming with progress indicator, zip-slip path traversal protection (`canonicalPath` check), and archive peek (browse zip contents before extracting).

### Phase 6 — Best-in-Class Extras (V3)
* [ ] **Built-in Minimal Viewers:**
  * **Image Viewer:** Black canvas, pinch-to-zoom, swipe between folder images, EXIF info sheet.
  * **Audio Mini-Player:** Floating pill player with dotted progress scrubber for `.mp3`/`.flac`/`.wav`/`.m4a`.
  * **Text / Code / Dotfile Viewer:** Read-only `Space Mono` viewer for `.txt`, `.md`, `.json`, `.log`, `.sh`, `.conf`, `.yaml` (up to e.g. 2MB).
* [ ] **Storage Analyzer:** Identify Large Files (`>100 MB`), Duplicate Files (grouped by size -> partial hash -> full SHA-256), and Empty Folders.
* [ ] **Nothing-Style Home Screen Widget:** Glance (`androidx.glance`) widget showing the dotted storage bar and quick Search / Downloads shortcuts.
* [ ] **External Storage (SD Card / USB OTG):** Detect mounted volumes via `StorageManager` and grant SAF tree access (`ACTION_OPEN_DOCUMENT_TREE`) seamlessly.

---

## 5. Planned Project Architecture

```text
app/src/main/java/com/akshat/dotfiles/
├── DotFilesApp.kt                  # @HiltAndroidApp + WorkManager config
├── MainActivity.kt                 # Edge-to-edge black system bars, permission gate, NavHost
├── data/
│   ├── local/
│   │   ├── DotDatabase.kt          # Room DB (TrashEntity, PinnedFolderEntity)
│   │   ├── TrashDao.kt
│   │   └── PreferencesManager.kt   # Jetpack DataStore (theme, dot density, sort, safety)
│   ├── source/
│   │   ├── LocalFileDataSource.kt  # java.io.File listing, copy/move/zip/hash streams
│   │   ├── MediaStoreDataSource.kt # Category counts, recent files, fast indexed search
│   │   └── StorageStatsSource.kt   # StorageManager / StatFs disk usage
│   └── repository/
│       ├── FileRepository.kt       # Unified file & operation APIs with Flow progress
│       └── TrashRepository.kt      # Soft delete, restore, WorkManager purge
├── domain/
│   ├── model/
│   │   ├── FileItem.kt             # Immutable UI/domain model (path, name, size, mime, isDir)
│   │   ├── FileCategory.kt         # IMAGES, VIDEOS, DOCUMENTS, AUDIO
│   │   ├── StorageInfo.kt          # totalBytes, usedBytes, categoryBreakdown
│   │   └── OperationState.kt       # Progress, Conflict, Success, Error
│   └── usecase/                    # CopyMoveUseCase, DeleteUseCase, SearchUseCase, ZipUseCase
├── ui/
│   ├── components/                 # DotStorageBar, DotPillButton, DotTile, DotContextSheet, DotTopBar
│   ├── home/                       # HomeScreen, HomeViewModel, HomeUiState
│   ├── browser/                    # BrowserScreen, BrowserViewModel, BreadcrumbBar, MultiSelectBar
│   ├── search/                     # SearchScreen, SearchViewModel
│   ├── trash/                      # TrashScreen, TrashViewModel
│   ├── viewer/                     # ImageViewer, TextViewer, AudioMiniPlayer
│   ├── settings/                   # SettingsScreen, CustomizationPreview
│   └── theme/                      # Color.kt, Type.kt, Shape.kt, Theme.kt
├── worker/
│   ├── FileOperationWorker.kt      # Foreground notification for large batch copy/move/zip
│   └── TrashCleanupWorker.kt       # Periodic WorkManager purge
└── util/
    ├── Formatters.kt               # Human-readable bytes (KB/MB/GB), relative dates
    ├── MimeResolver.kt             # Extension -> MIME + FileCategory mapping
    └── FileOpener.kt               # FileProvider URI builder + Intent launcher
```

---

## 6. Safety, Edge Cases & Testing Strategy

* **Sandboxed Test Bench:** Add a debug-only setting (`Generate Test Folder`) that creates `/storage/emulated/0/DotFiles_TestBench/` with nested folders, dummy `.txt`, `.jpg`, `.mp3`, and `.zip` files so all Copy, Move, Rename, Zip, and Trash flows are tested safely before touching real user files.
* **Scoped Storage Boundaries:** Gracefully handle `/Android/data` and `/Android/obb` on Android 11+ (display a clean `Restricted by Android` badge instead of crashing or showing empty error toasts).
* **Zip-Slip Protection:** Always validate `entryTarget.canonicalPath.startsWith(destDir.canonicalPath + File.separator)` before writing any unzipped entry.
* **Unit & Integration Tests:**
  * `ConflictNamerTest`: Verify `photo.jpg` -> `photo (1).jpg` -> `photo (2).jpg`.
  * `FormattersTest`: Verify binary/decimal size formatting and edge cases (`0 B`, `1024 B`, `>1 TB`).
  * `FileOperationsTest` (instrumented/Robolectric): Test atomic copy, cross-folder move, cancellation cleanup, and Trash restore when original parent directory no longer exists.
