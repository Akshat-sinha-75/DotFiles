# Dot Files

A quiet Android file manager for finding, opening and organizing files. The first release should make three things obvious at every step — which folder you are in, what will change and how to recover if something goes wrong.

**Personal build · 1.10** · This README sets the implementation order and release criteria. The [original design brief](dot_files_plan.md) preserves the visual specifications and feature ideas. Where the two differ, follow this roadmap.

## Run Dot Files

**[Install and run step by step](RUN.md)** · [Installable APK](dist/DotFiles.apk) · [File safety and recovery](docs/FILE_SAFETY.md)

Use JDK 17, Android SDK platform 35 and Build Tools 34.0.0. In Android Studio, open this directory and run the app configuration. On Windows, `./verify.ps1` builds debug and unsigned release APKs and runs lint and unit tests. Add `-Connected` with API 26 and 35 emulators online to include the Compose tests. The script can also use this workstation’s ignored local toolchain.

1. Tap **Allow storage access** once. On Android 11+, enable all files access for Dot Files and return. On Android 8–10, accept the storage permission. Scanning starts automatically. No individual folder selection is required.
2. Tap folders to navigate and the star to pin or unpin. Use breadcrumbs or Back to return. Tap the magnifying glass to expand search in a folder or Explore. Options controls sorting, direction and hidden names.
3. Tap a file to launch a compatible app. The info button shows metadata and a single-file Share action. Only temporary read grants accompany shared files. Long-press a file and drag across other files, then tap Share on the floating bar to open Android sharing.
4. Home remembers up to 12 viewer launches. Dot Files cannot tell whether another app rendered the file. Clear history or disable it in Options. Disabling history also removes existing entries. Removing a folder shortcut releases access and forgets associated pins and history without deleting files.
5. Internal storage and mounted volumes appear automatically. Android controls which locations are writable. Options → Connect a folder remains available for separate providers or if you decline broad access.
6. Open Info for details, preview or sharing. To rename one editable item, long-press it and choose More actions > Rename on the bottom bar. Long-press and drag to select files and folders together. The bottom bar offers Copy, Move, ZIP and Trash. Folder transfers use device storage. Choose a destination by browsing, then tap Copy here or Move here. The full-width Trash bar on Home contains recovery copies. Expiry is off by default.
7. Use **Search all files** or a category tile to search the automatic device index. It covers accessible shared volumes and excludes private app storage and restricted Android directories. Hidden entries follow the Show hidden files setting. Dot Files stores a private directory index, watches accessible device folders and checks metadata after reopening. New volumes, newly visible folders and missing caches require initial indexing. Open Analyze storage to check actual disk usage, compare file types, review large folders and find duplicates. Optional Usage Access separates app code, app data and cache from the remaining used space. Back restores the previous folder or report position. Duplicate checks are opt-in. Review the marked keeper for each group before sending extra copies to Trash.
8. **Options** switches between list and grid in the browser. Home options include compact rows and accent presets. Add the Dot Files widget from the launcher to see internal storage and open the app.
9. For a ZIP, use Info → Preview → Extract to new folder. To create a ZIP, long-press files and choose ZIP. Archives are limited to 1,000 entries, 16 path components and 256 MiB of expanded data. Interrupted archive jobs can leave partial output. Inspect the new folder or file before retrying. Text previews are limited to 2 MiB.

[Android sharing](docs/preview/sharing.png) | [Selection bar](docs/preview/selection.png) | [Light mode](docs/preview/lightHome.png) | [Storage analysis](docs/preview/analysis.png) | [Menu](docs/preview/menu.png) | [First launch](docs/preview/access.png) · [Home](docs/preview/deviceHome.png) · [Expanded search](docs/preview/search1.png) · [Image preview](docs/preview/picture.png) · [Android 8 icon](docs/preview/icon26.png) · [Android 15 icon](docs/preview/icon35.png)

The launcher uses an unchanged copy of `icon.png` in `app/src/main/res/drawable-nodpi/dot_art.png`. The adaptive icon adds a safe margin and supplies a separate monochrome ring for themed launchers. Replace the packaged copy when updating the artwork.

## Implementation decisions

- Device discovery uses Android’s all-files access on API 30+ and legacy storage permissions on API 26–29. Direct storage and the optional system picker are separate backends. The local sharing provider is private and only grants temporary access to one document.
- Single active transfer metadata is stored in an Android AtomicFile. Trash uses individual metadata records and app-private files. Expiry runs at launch when enabled. Room and a scheduled background worker remain optional future changes.
- Copies, moves, archive jobs and recovery operate while the app is open. No automatic overwrite. Backups, recovery limits and cancellation behavior are detailed in the [safety notes](docs/FILE_SAFETY.md).
- This is a locally signed personal build. Physical-device benchmarks, hardware removal, real cloud-provider behavior and store publishing are not certified.

### How it should feel

| Moment | Visible behavior |
| --- | --- |
| First launch | Allow storage access, then automatically discover shared volumes and scan files in the background. |
| Returning home | Show mounted volumes, categories, pinned locations and recent files. Keep the optional picker in Options. Let users clear or disable history. |
| Browsing | Show the location and scrollable breadcrumbs. Tap a row to open, long-press to select, use the menu for Info. Back dismisses overlays, clears selection, then returns to the previous folder and scroll position. |
| Finding | Filter the current folder immediately by name. Keep the scope visible. Distinguish an empty folder, no matches, loading, offline and access lost. |
| Copying | Show source, destination and final name before starting. Show progress and Cancel during transfer. Finish with **Show in folder** or a specific recovery action. |
| Lost access | Keep the location visible with **Reconnect** and **Remove shortcut**. Explain that removing a shortcut leaves its files intact. |

## Roadmap and validation goals

The personal build includes features from all seven milestones. The exit checks below are the original release criteria. See the [verification record](docs/VERIFICATION.md) for what was exercised and what still needs real hardware.

| Milestone | Work in order | Exit check |
| --- | --- | --- |
| 0 · Runnable shell | Restore Gradle wrapper scripts and JAR for the configured 8.9 distribution. Add manifest, launcher activity, resources, theme and test source sets. Test loading, empty, populated and error states with fixtures outside the shipped app. | A clean checkout builds on JDK 17. Launch debug and minified release builds on API 26 and 35. Run lint, unit tests and a Compose smoke test. |
| 1 · Read-only preview | Add a folder, persist granted access, list children, navigate, inspect metadata, open externally and share one file. Add pins, history, sorting, hidden-file toggle and in-folder filtering. | Pick a nested folder, restart, open a file, return to the same row, revoke access and reconnect. No write permission required for browsing. |
| 2 · Copy beta | Add destination browsing, create folder, single-file copy, conflict handling, cancellation and a persistent transfer record. Restrict writes to tested providers and capabilities. | Pass every applicable failure test below. Reopen the destination independently and compare bytes. The original remains unchanged. |
| 3 · 1.0 | Add rename where supported, list/grid switch, restrained motion, accessibility and performance tuning. Validate release builds. | Pass the release checklist. Disable any mutation that fails its safety tests. Publish the supported locations and known limitations. |
| 4 · Wider access | Evaluate optional all-files access for local storage, removable volumes, indexed media categories, device usage and scoped recursive search. | Denying broad access preserves the folder experience. Every result opens within its stated scope. Unmounting a volume leaves other locations usable. |
| 5 · Recovery and batches | Build restore and manual trash management first. Then add move, multi-select writes, explicit permanent delete and finally optional expiry. | Demonstrate restore after restart, missing parent, name collision, interrupted batch and unavailable volume. No silent fallback to permanent deletion. |
| 6 · Extras | Prioritize from observed use. Candidates include archive preview/extraction, image and text viewers, audio, duplicate analysis, widget and expanded customization. | Each addition passes the same accessibility, privacy and performance checks. Analyzer suggestions always require user review. |

## Storage and implementation

The checked-in Gradle files define Kotlin 2.0.21, Compose, Material 3, Navigation, DataStore, coroutines and Coil **2.7.0**, with min SDK 26 and compile/target SDK 35. The Gradle 8.9 wrapper, launcher and fonts are bundled. Recheck distribution requirements before publishing.

Keep one app module under `com.akshat.dotfiles`. Use constructor injection and a small application container. Use DataStore for settings and AtomicFile for the single operation journal. Treat a database, background scheduling, Hilt and a Coil major upgrade as separate decisions.

| Owner | Responsibility |
| --- | --- |
| ui/home, browser, transfer, settings | Compose renders immutable state from screen ViewModels. Save location IDs, query and scroll anchor. Reload files after process death. |
| ui/theme, components | Color, typography, spacing, motion, dot indicators, rows, sheets and accessible buttons. |
| domain | Entry identity, location, capabilities, sorting, conflict naming and transfer states. Keep Android UI types out. |
| data/storage | A common interface for listing, metadata, streams and supported mutations. Use DeviceStorage for shared volumes and TreeStorage for picker grants. |
| data/local | DataStore for preferences and small lists of pins/history. AtomicFile for durable transfer and trash records. Exclude sensitive history and device-specific grants from backups. |

### Storage rules

- Persist only the URI permissions actually granted. Recheck on resume and before operations. Treat provider identifiers as opaque. Never derive a filesystem path from a document URI. Track provider identity and document ID, refresh returned identifiers after rename, and allow unknown size or date.
- On Android 11 and later the tree picker restricts certain roots, including Download, and protected directories. Explain the limitation and offer a permitted subfolder. Check the [Android document access guide](https://developer.android.com/training/data-storage/shared/documents-files).
- For wider access, document why the core file manager needs it and review distribution eligibility before requesting it. Handle older Android versions separately. Discover volumes dynamically and retain restricted states. See [Android all-files access](https://developer.android.com/training/data-storage/manage-all-files).
- Open and share content URIs with temporary read access only. Use the private LocalDocumentProvider for local items. Handle unknown MIME types, a missing viewer and a file disappearing between tap and open.
- Label recent history **Recently opened**. Label indexed media by source. Show device capacity only for a known volume. Do not infer system usage by subtracting incomplete category totals. Hide unavailable metrics instead of inventing zeroes.

## File safety contract

**A failed copy must leave the source intact. A successful copy must identify the actual destination.**

1. **Plan.** Recheck access, supported operations, identity and available space when known. Reject self-copy. Offer Skip or Keep both, preserving extensions and treating .env as a single name. Require exclusive creation or a provider guarantee against overwrite. Recheck the actual returned name. Defer Replace.
2. **Record.** Persist an operation ID, source identity and metadata, destination parent, intended name and current step before writing. Record the created document URI immediately. Serialize conflicting writes and ignore duplicate taps.
3. **Transfer.** Stream with bounded buffers off the main thread. Use a unique staging file where supported. Report bytes for unknown totals. Check cancellation between chunks and close streams on every exit. Keep beta transfers in the foreground and explain interruption behavior.
4. **Verify.** Close the output, reopen it and compare byte count and a streaming SHA-256 digest with the bytes read. Check for source changes where detectable. Publish without overwriting, then confirm the final item is readable. Only promise atomic publication on a backend that guarantees it. If staging is unavailable, disclose partial visibility before copying.
5. **Recover.** On restart reconcile unfinished records against actual files. A process can die between creation and recording its URI. Never delete by filename alone. Clean up only proven, app-created partials. Show uncertain outcomes with **Inspect destination**. Retry must recheck conflicts and avoid duplicate completed work.

**Later moves and trash** · Prefer a supported same-volume move with verified identity. Across volumes, verify the copy and revalidate the source before removal. If identity or content is uncertain, retain both and report that outcome. Reject moving folders into descendants. Journal each batch item independently. For trash, record original parent, name, volume, trash identity and deletion time. Explain where files live and what uninstall does. Test restore before enabling deletion. Require explicit confirmation for permanent removal. Never purge an unrecognized item.

**Archives** · Before enabling extraction, reject absolute paths, traversal, symlink escapes and collisions. Enforce entry, depth and actual decompressed byte limits. Test malformed archives and cancellation in an isolated destination.

## Visual and performance budget

- Keep the original black canvas, 1 dp outlines, 20 dp tiles and pill controls. Use Doto for short headings, Space Grotesk for names and Space Mono for metadata. Bundle licensed fonts with fallback glyphs. Preserve extensions when truncating names and show the full name in Info.
- Reserve red for emphasis. Pair warnings with text and selection with a checkmark. Meet 4.5:1 contrast for normal text and 3:1 for essential controls. Support 48 dp touch targets, TalkBack, 200% text and disabled animations.
- Aim for 120–180 ms transitions. Cap the entire dot reveal at 300 ms, skip replay on return and avoid animating every row on large sorts. Show a single spoken storage summary. Add shared transitions only after profiling.
- Render cached content immediately with a refresh indicator. Cancel stale queries, discard late results from previous folders, use stable row keys and load thumbnails at display size. Keep directory queries, sorting, hashing and decoding off the UI thread. Scan in the background after permission is granted, keeping direct browsing available immediately.

### Proposed 1.0 targets

Measure a release-like build on a recorded midrange physical device. Use 30 runs for latency and a repeatable scroll trace. Keep local and remote provider results separate. These are initial targets, with no measurements yet.

| Scenario | Acceptance target |
| --- | --- |
| Cold launch to actionable Home | p95 ≤ 1.5 s |
| Open 1,000 local entries with cold app cache | p95 ≤ 500 ms to first usable rows |
| Filter 10,000 loaded names | p95 ≤ 150 ms from input to updated rows |
| Scroll mixed thumbnails for 30 seconds | Under 2% missed frame deadlines |
| Slow or offline provider | Visible loading feedback within 150 ms. Back remains responsive. Late results never replace a newer folder. |

## Public release checklist

- [x] Run a clean app build with assembleDebug, assembleRelease, lintDebug, testDebugUnitTest and connectedDebugAndroidTest. Smoke-test the installed minified build separately.
- [ ] Cover API 26, 29, 30, 33, 35 and the latest supported Android release. Include a low-memory device, read-only provider, removable storage and a slow provider.
- [ ] Generate disposable fixtures in an isolated debug location. Include empty folders, duplicate names, emoji, right-to-left names, dotfiles, zero-byte files, unknown sizes, 10,000 entries and a file larger than available RAM.
- [ ] Inject disk full, permission loss, concurrent rename, disconnection, failed close, digest mismatch, cancellation and process death at every transfer step. Assert unchanged source, no overwritten unrelated file, accurate outcome and safe restart.
- [ ] Exercise rotation, rapid Back, repeated taps, large fonts, TalkBack, offline launch, history clearing and missing viewers. Confirm logs contain no filenames, URIs or document content.
- [ ] Record build, device, OS, benchmark results and unresolved defects. Block releases for any known data loss, unintended disclosure, reproducible crash or unresponsive core flow.

## Manual verification

Run `./verify.ps1 -Connected` on disposable emulators. Supplement the automated tests with the following system checks.

- Choose a disposable folder with nested folders, a dotfile and files of different sizes. Cancel once, then grant access. Check filtering, sorting, details and the share handoff.
- Pin a folder, open a document in a viewer, return and restart. Verify the pin, recent entry and read grant survive. Disable history and check previous entries disappear.
- Revoke the test grant. Reconnect the same tree and verify access. Remove the shortcut and verify the original files independently.
- Rotate into landscape and search with the keyboard open. Check large text and the Back path.

See the [verification record](docs/VERIFICATION.md) for the completed checks and remaining real-device validation.
