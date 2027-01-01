# Dot Files file safety

## Access

The first-run permission allows Dot Files to scan and manage shared storage. Revoke it under Android Settings if needed. A private content provider serves individual files to external viewers with temporary read access. The optional folder picker is independent of device access. Removing a picker shortcut releases its persisted grant, while device access lasts until revoked in Android settings. Other apps’ private folders and protected directories remain outside the scan.

## Copies and moves

Long-press to select files and folders. Select Copy or Move and browse to a different editable directory. The confirmation lists the planned names. Existing files are never intentionally replaced. Keep both adds a numeric suffix. Skip conflicts leaves conflicting entries untouched.

For individual files, the app writes a uniquely named staging document and records transfer progress in a private atomic journal. It checks the bytes and SHA-256 fingerprint by reopening the staged document and again after publication. The Android document provider owns naming and rename behavior. There is no cross-provider atomic transaction. Avoid changing the source or destination in another app during a transfer.

Keep the app open. Cancel stops at a safe checkpoint. Completed batch items remain completed. A forced stop can leave a partial document. At restart, inspect the destination and any reported partial before retrying. Never assume an unrecognized file is disposable.

Move verifies the new file before moving the source to Trash. It may require space for the destination and a second copy in internal storage. A permission change or interruption may leave both copies. Check both locations before retrying.

## Trash

Trash stores a verified private copy before requesting deletion of the source. Restore uses each original parent folder, recreating missing local parents where possible. Existing names are preserved by assigning a numbered suffix to the restored item. Restore elsewhere remains available in the individual item menu. A partially completed batch may leave some items in Trash. After a successful verified restore the private recovery copy is removed. Deleting a Trash entry permanently erases that recovery copy. Empty Trash permanently deletes the recovery copies shown at confirmation, including nested folder contents. Cancel before confirming to keep everything. Stopping a running cleanup cannot recover items already deleted.

**Uninstalling, clearing app data or replacing the app with a differently signed build can lose recovery data. Restore important items first.** Uninstall also removes the history and pins. Expiry is disabled by default. When enabled, copies older than 30 days are purged on launch. Do not use Trash as your only backup.

## Folder operations

Use device storage or a mounted drive for recursive folder operations. Optional Android document providers still support individual file operations. Device roots, the protected Android tree, links and unreadable paths cannot be transferred as complete folders.

Folder copies create a new directory and verify each file. Empty folders and hidden files are included. An interrupted batch can leave a partial directory. Check both locations before retrying. The app blocks destinations inside selected folders and handles selected descendants once.

Trash stores a separate private recovery tree per selected folder. During a move, the destination and recovery copies must have matching manifests before source removal. The app rechecks original files before removing them and removes only empty directories. If interrupted during removal, check Trash as well as the partially remaining source. Restoring verifies the destination before the recovery tree is purged. Allow space for both destination and recovery copies.
