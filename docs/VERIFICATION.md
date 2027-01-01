# Verification record

## Environment

Windows, JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 34.0.0. Local x86_64 Android 8.0 (API 26) and Android 15 (API 35) emulators. Tests used disposable files under Download/DotBench. No personal files or messages were used.

## Automated coverage

- JVM tests for device paths and media categories, sorting, hidden names, matching 10,000 synthetic entries, history, conflict names, cancellation, simulated I/O failures, verification, directory cycles, scan bounds and archive limits.
- Android tests for the storage-access landing screen, retry and recreation, real-folder UI supplied with fixtures, read-only intent grants, identity encoding, privacy settings and widget inflation.
- Debug compilation, optimized release build with R8, lint and APK signature verification.

Run [the verification commands](../RUN.md) to generate fresh reports in `app/build/reports`. The automation does not operate the system picker, delete user files or test external services.

## Manual checks during development

| Area | Observed behavior |
| --- | --- |
| Folder grant | Picker cancel returned Home. An added folder and pin survived a cold restart. Revoking the persisted grant exposed Reconnect. Selecting the folder again restored access. Removing the shortcut released persistent access and left the original file intact. Android can hold a temporary grant through the current activity. |
| File handoff | A separate local test viewer saw a read-only grant and read the expected data on both API levels. The stock Android 8 HTML Viewer failed because this emulator lacks WebView. External rendering depends on installed apps. The share sheet was opened and dismissed without sending a message. |
| Browsing | Filter, reset, size sort, dotfile visibility, details, grid, folder creation and rename worked. Android 15 listed 1,000 real test files and located the expected match. Android 8 kept the matching row visible above the landscape keyboard. Android 15 was checked with text at 200%. |
| Copy | SHA-256 from an independent shell check matched the original. A collision produced a numbered sibling. Three files completed as a batch. Force-stop during a 128 MiB copy produced a recovery notice identifying the partial document on both devices. |
| Recovery | A verified move left a private recovery copy. A separate file was sent to Trash, the app restarted, and a replacement file placed under the original name. Restore with Keep both preserved both byte sequences. Permanent removal was checked with a disposable archive on Android 8. |
| Explore | Nested matching and duplicate detection ran against the connected trees. The same PNG appeared in the original folder and the extracted folder. |
| Previews | Text, the supplied PNG and a generated silent WAV opened. Play and Pause responded. A two-file ZIP was created, listed and unpacked on both emulators. Independent SHA-256 checks matched both originals. |
| Packaging | The launcher icon appeared on both systems. The widget provider was registered on both systems. The Windows runner built, installed and launched the debug application on a running emulator. |

## 1.1 final package

The app build passed 19 JVM tests and 11 instrumented tests each on Android 8 and 15, with zero failures and skips. Lint reported no errors, 33 plugin or dependency update warnings and a distribution policy warning for MANAGE_EXTERNAL_STORAGE. The minified APK passed v2 and v3 signature verification.

Fresh installs opened the device permission card without any fixture browser. The Android 8 emulator needed its on-screen navigation enabled to avoid a system UI crash in the permission dialog. On the corrected device, Android’s Allow action populated 36 items. Android 15 returned from All files access and indexed 1,043 items. Counts reflect these disposable test volumes. Both devices reopened at the populated dashboard with no folder selection. The Android 15 release also found nested files through search and handed a single file to a separate viewer that checked the bytes and read-only permission. The direct storage adapter was exercised with a filename collision and independent byte verification during development.

APK SHA-256 · `d1546166de9a20fb987e20cbe62be676cfa3e4eba084cf83d8eb270026b21d50`

## 1.2 personal build

21 JVM tests passed. All 11 connected tests passed on each of API 26 and API 35. Lint returned zero errors and 34 warnings. APK v2 and v3 signatures verified.

On API 35 the signed release indexed 1,043 items. A search for a disposable test file changed from zero results to one, updated from 4 B to 17 B and returned to zero on deletion without refresh. A file created while force-stopped appeared after cold launch. Light mode persisted through that restart. Storage analysis showed 1,022 files and excluded directories. Screenshots are in docs/preview.

APK SHA-256 7B9394E8F54F0BBB318BC305B888BF236ABBBA421AB1B7686C60C8BEEC54AB16

## 1.3 personal build

21 JVM tests and 14 Android tests on each of API 26 and 35 passed. New tests cover drag selection, multi-stream read grants and first-page rendering of a generated PDF. Lint reported zero errors and 34 warnings. APK v2 and v3 signatures verified.

The signed build on API 35 selected two images by dragging in Explore. A second drag selected a ZIP and PNG in a folder. Switching to list preserved the selection and Android displayed both files in its chooser. No external delivery was attempted.

APK SHA-256 4C7F6FCA0ADEF0216F5A3CB53C2E93BCC5C5B83005F7D8C259D1FC4DA9308F2E

## 1.4 personal build

21 JVM tests and 16 tests on each of API 26 and 35 passed. Lint reported zero errors and 34 warnings. The emulator batch used two folders and one file, including a nested hidden file and an empty folder. Tests covered ZIP entries, self-copy rejection, copying, moving, recovery, Trash and purge. The mixed drag test checked folder selection, deselection and All shown. The signed build was checked on Android 15. APK v2 and v3 signatures verified.

APK SHA-256 2642520989ec54c42ac22a0d2a650bc80baab87e81036f05bd4accba3f8392df

## 1.5 personal build

21 JVM tests and 16 tests on each of API 26 and 35 passed. Lint reported zero errors and 34 warnings. The folder UI test checked collapsed search, expansion, filtering, clearing and dismissal. The icon actions and selection count were checked after dragging over two images. The signed build was checked on Android 15. APK v2 and v3 signatures verified.

APK SHA-256 45f93f885e2d0367d6fb35ddaccb70dcacefd4c0152799e07fc49c6a7c7615fc

## 1.5.1 personal build

21 JVM tests and 17 tests on each of API 26 and 35 passed. Lint reported zero errors and 34 warnings. APK v2 and v3 signatures verified. On Android 15, two frames with two selected folders showed zero changed samples inside both card interiors and 85 changed samples in the gap. Selection surface opacity was checked in both themes.

APK SHA-256 f76ff2187538e6f348777748612014d3d004286c68d19299defb1a5fd94e1e4d

## 1.6 personal build

23 JVM tests and 17 tests on each of API 26 and 35 passed. Lint reported zero errors and 34 warnings. APK v2 and v3 signatures verified. Android 15 signed build checks covered the six category tiles, 13 launcher apps, 1,021 personal downloads, folder totals and file sizes. The Download folder showed 1,022 indexed files including content excluded from personal categories. Counts reflect emulator fixtures.

APK SHA-256 fc50120d6f3c9230291ae77dd80f08977dde9c72cb8d4cb0c64323c2dc273e95

## 1.6.1 personal build

23 JVM tests and 17 Android tests on each of API 26 and 35 passed. Lint returned zero errors and 34 warnings. Verified APK v2 and v3 signatures, count-only home tiles, simplified folder details and Rename in the selection menu on API 35.

APK SHA-256 ad8976cb838a7777d098785ebb7b1138a80d90e2cf968783be4736742a2bc048

## 1.7 personal build

23 JVM tests and 18 Android tests per emulator passed on API 26 and 35. Lint returned zero errors and 34 warnings. APK v2 and v3 signatures verified. Tests covered Home navigation, both Trash layouts, missing local parent recreation, collision-safe batch restoration and MediaStore visibility before deletion, after deletion and after restoring a file and an album. The signed build displayed both test thumbnails and restored two images to their original paths. MediaStore reported both images under their original album. Nothing Gallery itself was not tested.

APK SHA-256 669038f0fa9ebff5e9fff18cfd67378d084a02223381024b32085c39403429c7

## 1.7.1 personal build

23 JVM tests and 19 Android tests per emulator passed on API 26 and 35. Tests covered cancelling and confirming Empty Trash and clearing a mixed batch of disposable recovery files and folders while retaining restored copies. Verified APK v2 and v3 signatures.

APK SHA-256 ca6726ab8789ebbc02052c808924321d2bd1b6637203f6ade249ba64b2a3ec38

## 1.7.2 personal build

23 JVM tests and 20 tests per Android emulator passed on API 26 and 35. Tests covered cancelling and confirming deletion of selected Trash items, distinct keys for matching filenames and preservation of the unselected file after reloading the vault. Verified APK v2 and v3 signatures.

APK SHA-256 57e5ccf425225527dd557863ae066ae683fd72fbf7347ba2b8458476aa91020a

## 1.8 personal build

24 JVM tests and 20 Android tests per emulator passed on API 26 and 35. The mixed operation test covers changed keepers, same-size nonmatches, recovery of extras and hidden files in two nested hidden directories. Android 15 signed build checks included the disk chart, duplicate comparison and navigating into .DotHidden180/.Sub to find a dot-prefixed text file. After wording fixes, reran JVM tests and the API 35 suite. Verified APK v2 and v3 signatures.

APK SHA-256 5033459fd4fd084c5dffcc010068ebb4ca1fc02d970b389e624e47ff1105b008

## 1.9 personal build

27 JVM tests and 20 Android tests per emulator on Android 8 and 15. Added accounting tests covering cache, indexed app media, recovery copies, denied access and inconsistent totals. Signed APK checked on Android 15 with a 48-folder test directory. Compared label bounds before and after Back in list, grid, Empty folders results and the Download row of the analyzer. All four matched.

APK SHA-256 cba37221f101347d56b0056f2dc6ba649c654f310d8c0a21e658164c75c3e619

## 1.10 personal build

27 JVM tests and 21 Android tests per emulator on Android 8 and 15. Android 15 release launcher showed six red dots and opened Dot Files from Meter6.

APK SHA-256 3e9382e2d6a7c9f103889bbf37c9b2852b27be238a9f570ff462c47e156c53c1

## Limits

This is a personal build. No physical handset, SD-card removal, USB disconnect, remote cloud provider, long-duration disk exhaustion, elapsed 30-day expiry, TalkBack session or Play Store submission was tested. Performance budgets in the roadmap are goals, not measured device benchmarks. Some fault cases were simulated with streams. The system checks above span development builds, with a final signed build smoke test recorded separately.
