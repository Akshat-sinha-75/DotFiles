# Running Dot Files

## Storage icon

Open Dot Files once after installing. Each of the 20 dots represents 5% of internal storage, rounded to the nearest dot. The ring starts at the original red dot and fills clockwise. The app checks on foreground entry, every minute while visible and approximately every 30 minutes in the background. Android can defer background jobs. The icon uses disk statistics without reading file contents. Themed icons can hide the red color. Some launchers cache icons or remove pinned shortcuts when the active launcher entry changes. Re-add the current shortcut from the app drawer if needed.

## Install the ready-made APK

1. Find `dist\DotFiles.apk` in this project. It is a locally signed, minified Android build for Android 8.0 or newer.
2. Connect the phone over USB and choose File transfer. Copy the APK to Downloads on the phone. USB debugging is unnecessary for this method.
3. Open the phone’s Files app, tap the APK and choose Install. If Android asks, allow this Files app to install unknown apps for this installation. You can turn off that permission afterward.
4. Tap Open, then **Allow storage access**. Android 11 and newer opens the system settings page. Turn on access for Dot Files and press Back. On Android 8–10 accept the storage prompt.
5. Dot Files scans accessible device storage automatically. Tap **Internal storage**, a category or **Search all files**. Tap the magnifying glass in a folder or Explore to expand search. The X clears a query and closes an empty search. No folder selection is required. Use the menu to include hidden files or connect a separate provider. Android-protected areas remain inaccessible.

6. Tap **Analyze storage** to compare file counts and sizes, then open any category or review duplicates, large files and empty folders. Internal capacity includes space used by Android. Category totals cover indexed files across accessible volumes. Generated files appear under Other and in folders.
7. Open the top-left menu to switch **Light mode** on or off. Your choice is saved.

8. In a folder or Explore, tap the grid or list button at the top to switch layouts. The setting persists. Images, video frames and the first page of readable PDFs appear as thumbnails. Other formats use extension labels. Use the home menu for compact rows.
9. Press and hold a folder or file, then drag across more items. Drag back to shrink the range or tap other items to toggle them. **All shown** includes folders. Selecting a folder includes all its nested and hidden files.
10. Use the bottom island to **Copy**, **Move**, **ZIP** or send items to **Trash**. Choose a different destination for Copy or Move. ZIP saves beside the first top-level selection. To share a folder, ZIP it first, then select the archive and tap **Share**. Hold any action icon to see its label. Select one editable file or folder and tap the three-dot menu on the island to rename it. Use the same menu to invert the selection or reach actions that do not fit on a narrow screen. Tap X or Back to clear selection.
11. Use **Internal storage** or a mounted drive for folder actions. Press Back to return to your scroll position in the parent folder, results or analysis. Tap Home to leave the entire path. Open the full-width **Trash** bar on Home. Keep the app open during transfers. ZIP limits are 1,000 entries, 256 MiB of uncompressed data and 16 path segments.

12. Home category tiles show counts only. Size information is available in Details and Analyze storage. **Downloads** includes personal files in Download and Downloads folders, including their subfolders. These files also appear by type. Storage analysis counts each file once.
13. Open **Analyze storage** and tap **Allow usage access**. Choose **Dot Files** if prompted and turn on usage access. Press Back to refresh. The largest categories appear first. Bar colors match the rows. System & reserved estimates the difference between Android's physical capacity and the user data partition. Unclassified includes inaccessible files, other profiles and filesystem overhead. Apps exclude indexed Android/media files and Dot Files Trash because those have their own categories. Tap **Apps** to compare launcher apps and open system App info. Android's per-app figures can include shared media and Trash. The aggregate also covers apps without launcher icons. Without this optional grant, individual entries show package sizes only and apps remain grouped with unclassified space.
14. Folder sizes include indexed files in nested folders. Enable Show hidden files to include hidden entries. Inaccessible locations and unknown sizes can make totals incomplete. Use the info icon for a folder's file count or a file's formatted size.

15. In **Trash**, choose **List** or **Detailed**. Tap a row to select it, add other items or choose **Select all**, then tap **Restore**. The restore icon on a single row also returns it directly to its original location. Missing local parent folders are recreated when permitted. Name conflicts get a numbered suffix. To choose a different folder, open the row menu and tap **Restore elsewhere**.
16. For albums restored with an older version, open the top-left Home menu and tap **Sync Gallery** after indexing finishes. This asks Android to index accessible media on the device without copying files. Reopen Gallery and check the album. Private folders, hidden folders and locations marked with .nomedia can remain excluded. The gallery app controls its own permissions, filters and caching.

17. To permanently clear all recovery copies, open **Home > Trash**, tap **Empty Trash** below the view controls, review the count and size, then tap **Delete forever**. No selection is required. If some rows are selected, clear the selection first. Cancel keeps everything.

18. To delete only some recovery copies, tap the items in Trash. Check the count in the bottom bar, tap **Delete forever**, then **Delete**. Cancel keeps your selection. **Empty Trash** is hidden during selection.

19. Open **Analyze storage** for device capacity, free space, cleanup tools, shared file types, top-level folders and package sizes. Folder, Downloads and file-type views overlap. Only the file-type breakdown counts each indexed file once.
20. Tap **Duplicate files** to compare the contents of non-empty files with matching sizes. The review defaults to keeping the oldest dated copy in each group. Tap a radio button to change which copy stays or uncheck a group to skip it. Search shows whole matching groups. Tap **Remove duplicates** and confirm to move writable extra copies to Trash. Review Trash before deleting permanently. Keeping recovery copies takes internal space.
21. Turn on **Show hidden files** in Options to browse dot-prefixed folders, their nested files and hidden results in categories. Android-protected locations remain restricted. Generated files stay out of personal categories. The visibility setting does not change Gallery indexing.

After initial indexing, Dot Files loads a private cache of filenames, paths and metadata. Local directory watches update the interface while the app runs. Android can stop the process or drop events. Background metadata checks catch missed changes on reopening and periodically while running. Initial indexing also runs for new storage, previously hidden folders or after cache loss. Optional document providers use separate refresh behavior.

The APK uses the local Android debug certificate for personal testing. Keep the same signing key for upgrades. A different signature can block installation. Restore Trash and save important data before considering an uninstall. No Play Store signing credentials are included.

## Run on the prepared Windows emulator

1. Open PowerShell.
2. Run the commands below. The second command builds the debug variant, starts the local Android 15 emulator, installs the app and launches it.

```powershell
Set-Location -LiteralPath 'D:\DEV\Dot Files'
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run.ps1 -Emulator
```

3. Wait for the virtual phone to finish booting. The local emulator configuration is stored in `.tools\avd` and uses Windows Hypervisor Platform. This folder stays on this computer. On another computer, use Android Studio.
4. Close the emulator when finished. If an existing emulator already owns port 5554, use a specific serial instead.

## Run from Android Studio

1. Open Android Studio and select **Open**. Choose the directory containing `settings.gradle.kts`, not the app subdirectory.
2. Select JDK 17 as the Gradle JDK. Use SDK Manager to install Android SDK Platform 35, Build Tools 34.0.0 and Platform Tools. Accept any required SDK licenses.
3. Sync the project. In Device Manager create a virtual device running API 26 or later, or connect an authorized Android phone with USB debugging enabled.
4. Select the **app** configuration, choose the device and click Run.

## Build and install over USB from Windows

1. Enable Developer options and USB debugging on the phone. Connect it to this computer and accept the debugging prompt only on a device you trust.
2. In the project directory run `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run.ps1`.
3. With multiple devices connected, list them with `& .\.tools\platform-tools\adb.exe devices` and pass `-Serial SERIAL_FROM_LIST` to the script.
4. Turn off USB debugging afterward if you no longer need it.

## Repeat the checks

From the project directory run `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\verify.ps1`. Add `-Connected` only with disposable test devices connected. Instrumentation testing can reinstall and remove the app and its data. Keep personal devices disconnected from test runs.

The debug APK appears in `app\build\outputs\apk\debug`. The release artifact under `app\build\outputs\apk\release` is unsigned until signed separately. The prepared installable build is in `dist`.

See [file safety](docs/FILE_SAFETY.md) before trying file changes.
