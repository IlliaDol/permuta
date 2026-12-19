# Permuta

> **Disclaimer:** Permuta is an early hobby project, provided as is and without warranty. The author takes no responsibility for data loss, lockouts, security breaches, device problems, or any other damage caused by using the app, modified or third-party builds, or device and OS behavior. Permuta is not intended for professional, enterprise, or high-security use. Use it at your own risk.

Permuta is a small, open-source Android app locker. You create one or more locks, assign apps to them, and Permuta asks for the right code when an app opens. By default, the keypad shuffles the positions of your code symbols each time a lock opens and after each wrong code. It does not reshuffle after each key press. You can also choose a fixed layout (Manual fixed layout) that you arrange by hand. The Permuta app itself is locked with an owner code.

Permuta is inspired by GrapheneOS's permuted passcode entry (and mostly by this post: https://x.com/Intelligence_ai/status/2132995321836052915). It brings scrambled, permutation-based code entry to Android so the code is harder to learn by watching your finger movements. This is an original, clean-room implementation under the MIT License, not copied GrapheneOS code.

**Early release: important limits**

Permuta is an early release. It is a deterrent against casual access and shoulder-surfing on a phone that is already unlocked. It is not a security boundary.

- It does not stop ADB, root, Safe Mode, or someone who knows your phone PIN or password.
- Recents thumbnails and notification text of protected apps are not hidden.
- A camera that sees your screen once can map the finger positions of the keypad, even when the keys change order next time.
- Screenshot and screen-recording blocking applies only to Permuta's own screens (the app and the lock overlay). It does not block screenshots or recording of protected apps.
- If you lose both your owner code and your recovery code, you must use Safe Mode, ADB (`adb shell pm clear io.github.illiadol.scramblelock`) or uninstall Permuta. This erases all locks. The tamper guard can block the Settings pages you would normally use.
- If the vault cannot be read, Permuta blocks protected apps and can block Settings pages that show Permuta's label. Use **Hold to erase Permuta data** on the error screen, Safe Mode, or ADB to recover.
- 1.5.2 and older builds used a test signing key. Uninstall them before you install 1.5.3 or newer. 1.5.3 and newer update in place. 1.5.3 and 1.5.4 are superseded by 1.5.5; use the latest GitHub Release.
- Permuta is distributed as a sideloaded APK on GitHub Releases. It is not on Google Play. The `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission would need a Play policy declaration, so a Play release is not planned.

**Privacy at a glance**

- **No network permission.** The app cannot access the internet.
- **No trackers, no analytics, no ads.** There is no telemetry, crash reporting or advertising library.
- **All data stays on the phone.** Locks, codes, settings and logs are local only. Nothing is sent anywhere.
- **Setup needs only Accessibility.** The lock screen is an Accessibility overlay, so "Display over other apps" is not needed. See [Setup guide: Accessibility only](#setup-guide-accessibility-only) for the 5 steps.

**Permissions and why**

| Permission or access | Why Permuta uses it |
| --- | --- |
| Accessibility service (special access, not a manifest permission) | Sees which app comes to the front and draws the lock screen as an Accessibility overlay. In tamper-guard packages only, it reads window text to look for Permuta's own label. It does not store screen content. |
| `HIDE_OVERLAY_WINDOWS` | Android 12+ permission that blocks other overlays from covering the app and the lock screen. |
| `POST_NOTIFICATIONS` | Android 13+ runtime permission for security alerts: service turned off, lock could not be shown, vault unreadable. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional. Opens the system dialog to keep the lock service awake. Permuta is sideload-only; this permission would need a Play policy declaration. |
| `io.github.illiadol.scramblelock.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | App-private signature permission added by AndroidX for the screen-state receiver. It grants no access to other apps or the network. |

Permuta does **not** request `INTERNET`, `SYSTEM_ALERT_WINDOW` ("Display over other apps"), `QUERY_ALL_PACKAGES`, device admin or any account permission.

- **App name:** Permuta
- **Package name:** `io.github.illiadol.scramblelock`
- **Version:** 1.5.6 (versionCode 12)
- **License:** MIT (see [LICENSE](LICENSE)) · third-party notices in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)
- **Min Android:** 10 (API 29) · **Target:** Android 17 (API 37) · **Compiled with:** SDK 37.2

## Screenshots

These images are rendered from Compose previews (not from a physical phone). The lock screen, layout editor and search screens look the same in 1.5.5.

| Lock screen, digits (dark) | Lock screen, letters + digits (dark) | Lock screen, manual layout (light) |
| --- | --- | --- |
| ![Lock screen with a shuffled 0-9 keypad](docs/screenshots/lock-digits.png) | ![Lock screen with a shuffled 36-symbol keypad](docs/screenshots/lock-letters.png) | ![Light lock screen with a fixed 0-9 layout](docs/screenshots/lock-manual-light.png) |

| Manual layout editor (light) | Lock editor app search (light) |
| --- | --- |
| ![Manual layout editor with tap-to-swap keys](docs/screenshots/layout-editor.png) | ![Lock editor with an app search field and filtered app list](docs/screenshots/lock-editor-search.png) |

## Features

### New in 1.5.6 (anti-video & security hardening)

- **Shuffle every key (new default).** New locks and owner codes now use `AUTO_EVERY_KEY`, which performs a fresh, independent `SecureRandom` shuffle after every single tap. This eliminates repeated-digit and thumb-trajectory coordinate correlation against obscured-screen video inference attacks. **Shuffle per attempt** (`AUTO_EVERY_ATTEMPT`) remains selectable for faster daily typing on larger keypads (note: keys stay fixed during one entry, so repeated digits in a single code still land on the same spot), and **Manual fixed layout** (`MANUAL`) stays available with a warning that fixed layouts are vulnerable to video attacks even when the screen is hidden.
- **Anti-tracking spatial jitter.** In non-manual modes, the keypad shifts slightly within safe spare space using `SecureRandom` when tiles are comfortable (40 dp or larger).
- **Side-channel suppression.** Tap ripples (`indication = null`) are disabled on non-manual key tiles, and sound effects and haptic feedback are disabled on both the app window and the lock overlay.
- **Recovery lockout bypass fixed.** `RecoveryResetScreen` now loads the persisted lockout deadline from `LockoutTracker` on entry and refuses to run PBKDF2 `verifyRecovery` while locked out.
- **Constant-time recovery token check.** `LockStore.completeRecoveryReset` compares the one-shot recovery token using `MessageDigest.isEqual`.
- **Stronger trivial-code policy.** `CodePolicy.isTrivial` also rejects step-±2 and modular wrap-around runs (`024680`, `135791`, `890123`), consecutive pair repeats (`112233`), and 6+ symbol codes with only 2 distinct symbols (`111211`).
- **Usability improvements.** Added a one-tap **Clear** button beside **Delete** when more than one symbol is entered, and synced the owner gate theme when returning to the gate after a theme mode change.
- **Code cleanup.** Stripped comments across Kotlin sources, `AndroidManifest.xml`, `accessibility_service_config.xml`, `app/build.gradle.kts`, and `app/proguard-rules.pro`.
- **Version 1.5.6 (versionCode 12).** The in-app footer shows 1.5.6.

### New in 1.5.5 (security review fixes)

- **Foreign window events no longer drop a lock.** Assistants and Circle to Search, Bixby and edge panels, permission and Play services dialogs, and split-screen divider changes can send window events while the locked app is still in front. The service now checks the real top application window before it removes a lock. It drops the overlay and evaluates the new app only when a different app is really in front. If the front window cannot be read, the lock stays.
- **Screen-unlock relock retries.** After screen on or user present, the service checks the foreground app immediately. If the front app is null or transient on a slow ROM, it retries every 250 ms for up to 3 seconds. If the screen is unlocked and the front app still cannot be read, the service fails closed and sends the phone home.
- **Go home is fail-closed.** Cancel, a wrong tamper code, and fail-closed paths call `performGlobalAction(GLOBAL_ACTION_HOME)` first, with a HOME intent fallback. The lock overlay is hidden only after the real front app changes. If HOME is blocked by the ROM, a shown lock overlay stays in place.
- **Recovery code cannot be lost during setup.** The owner lock and the new lock after a recovery reset are held in memory and saved only after the owner taps **I wrote it down**. The recovery code stays on screen until then. If the app is closed before confirmation, nothing is saved and setup starts again with a new code.
- **Sliding owner session.** The 60-second owner session extends on every touch in the app instead of ending during a long lock wizard. It still clears when the app goes to the background or the screen turns off.
- **Vault decrypt failures are classified.** A missing key, bad GCM tag or padding, an unrecoverable key, or damaged vault JSON fails closed at once. Keystore or provider availability errors are retried 3 times with a 250 ms delay before the vault becomes unreadable. The waiting screen refreshes when an automatic retry finishes.
- **Notifications hide their text on the lock screen.** Security alerts use `VISIBILITY_PRIVATE` instead of public visibility.
- **Tamper guard covers Play Protect.** `com.google.android.gms` (Google Play services) is in `TamperGuardPackages` for Play Protect and uninstall warning screens, best effort. Launchers are skipped in the app list but are not label-guarded: a launcher shows Permuta's label on the home screen, so a label check would lock the home screen.
- **Release hygiene.** `releases/Permuta-1.5.3-release.apk` is removed from the repository and `.gitignore` no longer whitelists `releases/*.apk`. Release APKs are published only on GitHub Releases. The v1.5.3 GitHub Release notes are marked as superseded by 1.5.5. The Release workflow validates the Gradle wrapper with pinned `gradle/actions/wrapper-validation` and publishes a `Permuta-<version>-release.apk.sha256` checksum file next to the APK.
- **More unit tests.** New tests cover the strict vault parser (including a 1.5.3-format vault fixture), permanent versus retryable decrypt failures, the overlay foreground decision, and the sliding owner session.
- **Accessibility declaration.** `android:isAccessibilityTool` is left at its default `false` because Permuta is an app locker, not a disability accessibility tool. The overlay works with the default; setting it true would misstate the service to the system.
- **Version 1.5.5 (versionCode 11).** The in-app footer shows 1.5.5.

### New in 1.5.4 (security review fixes)

- **Lock overlay tied to the app in front.** While a lock is shown, a change to another app hides that lock and evaluates the new app. After a correct code, the service checks the app in front again and unlocks only if it matches the lock. A lock no longer stays over the home screen or another app.
- **Tamper guard checks content updates.** The service also listens for throttled window content changes while a guarded package is in front. When the window exists but Permuta's label is not rendered yet, checks repeat during the first second. The guard covers more OEM Settings, security, app-management, installer and app-store packages (Samsung, Xiaomi/MIUI, OPPO/OnePlus/Realme, Huawei/Honor, vivo and others).
- **Recovery from a broken vault.** Decryption never creates a new Keystore key. If the vault is unreadable, protected apps go home and Settings, installers and stores are blocked only when the window shows Permuta's label. The vault error screen offers a hold-to-confirm **Hold to erase Permuta data** button. README documents Safe Mode and `adb shell pm clear` as real recovery.
- **1.5.2 was a test build.** 1.5.2 used a different test signing key. Its APK was removed. Uninstall 1.5.2 once, then install 1.5.5. 1.5.3 and newer update in place with the permanent release key. APKs are published only on GitHub Releases.
- **Vault integrity.** A damaged lock or assignment entry now puts the vault into the unreadable state (fail closed) instead of being dropped. `completeRecoveryReset` requires a one-shot token from a successful recovery check.
- **Lockout clock safety.** The lockout record stores its write time. A smaller elapsed clock (reboot) triggers the reboot penalty even if the boot count is unreadable, and the remaining delay is capped at the policy maximum.
- **Recovery hardening.** PBKDF2 verification of the recovery code runs outside the store monitor. Recovery attempts use the persistent lockout delay. The recovery code field is masked, uses the password keyboard type and turns off autocorrect.
- **Settings and Play Store excluded from the app list.** Packages guarded by the tamper guard cannot be assigned a normal app lock, because that assignment did not work. The "Show Settings app" filter is removed.
- **Smaller fixes.** The wrong-code log is stored in the encrypted vault. Security notifications use lock-screen visibility (set to public in 1.5.4 and changed to private in 1.5.5). The dead `AUTO_ON_OPEN` keypad mode is removed; old vaults load it as Automatic shuffle. The unused `LockActivity` is removed. Release workflow actions are pinned to commit SHAs and the Gradle wrapper checksum is set. Third-party notices are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
- **Version 1.5.4 (versionCode 10).** The in-app footer shows 1.5.4.

### New in 1.5.3

**Superseded by 1.5.5.** 1.5.3 had early lock-overlay bugs that were fixed in 1.5.4 and 1.5.5. Use 1.5.5. The 1.5.3 APK was removed from the repository tree in 1.5.5; its GitHub Release asset is kept for history only.

- **First public release signed with the permanent Permuta release key.** The release APK is signed with the permanent release keystore (alias `permuta`, certificate `C=DE, O=IlliaDol, CN=Permuta Release`, SHA-256 fingerprint `49:0F:15:33:55:08:B4:16:85:C6:78:71:D4:7C:F1:F5:B6:95:31:0C:DF:F6:4D:91:C2:CC:5E:F8:CA:55:D0:8B`). The keystore and its passwords are not in this repository.
- **Version 1.5.3 (versionCode 9).** The in-app footer shows 1.5.3.

### New in 1.5.2 (test build)

- **Test build:** 1.5.2 and older public APKs used a test signing key, not the permanent release key. Uninstall them before you install 1.5.3 or newer. The 1.5.2 APK was removed from the repository.
- **Restored the original simple lock icon.** The launcher icon and `docs/logo.png` are the simple white padlock on dark navy `#0B1020`, as in ScrambleLock 1.0.0 and 1.1.0: a rounded shackle, a rounded body and a keyhole. The adaptive icon uses the original vector foreground for both the normal and monochrome layers, and legacy PNG icons are included for all densities. The P padlock mark is kept only as `docs/logo-p.png` and `docs/logo-p.svg`.
- **Version 1.5.2 (versionCode 8).** The in-app footer shows 1.5.2.

### New in 1.5.0

- **Renamed to Permuta.** The app label, screens, notifications, setup guide and README now use the name **Permuta**. The package name stays `io.github.illiadol.scramblelock`, so the app data format is unchanged. Builds before 1.5.3 used a test signing key; see [Upgrading](#upgrading).
- **Launcher icon.** A simple white padlock on dark navy `#0B1020`, with legacy PNG icons, an adaptive icon and a monochrome icon for Android 13+ themed icons. The logo is at `docs/logo.png`.
- **All 1.4.0 features are kept.** No security or lock behavior changed.

### New in 1.4.0 (security hardening)

- **Permuta's own UI is locked with an owner code.** On first run you create a 6-digit owner code. The app shows the same scrambled keypad until the owner session is valid. The session lasts 60 seconds in memory and clears when the app goes to the background or the screen turns off. Since 1.5.5 it is a sliding idle timeout that extends on touch. Lock and app changes need a valid session, except on first run and when adding a new unassigned app.
- **Persistent write-ahead lockout.** The wrong-code attempt is counted and saved to disk before the code is checked. The delay uses `SystemClock.elapsedRealtime` plus `Settings.Global.BOOT_COUNT`; after a reboot the full penalty starts again. The counter resets only on a correct unlock. New tiers: 20 or more wrong codes = 1 hour, 30 or more = 6 hours.
- **Tamper guard.** Settings, the installer, the permission controller and the Play Store are protected while their window shows Permuta's own app label (App info, force stop, uninstall, Accessibility service page, Display over other apps page, uninstall dialog). They ask for the owner code. A wrong code or Cancel sends the user to the home screen. No device admin is used.
- **Fail-closed vault.** The old plaintext fallback is gone. Encryption failure never writes plaintext. If decryption fails after the phone is unlocked, the vault enters an Unreadable state: it refuses all writes, keeps a small plaintext list of protected package names, sends those apps to the home screen and posts a notification. A decrypt failure while the keyguard is locked is treated as "retry later", never as an empty vault. Old `plain:` vaults are migrated once.
- **Hardened lock screen.** `setHideOverlayWindows(true)` on Android 12+, `filterTouchesWhenObscured`, accessibility data sensitivity on Android 14+, `FLAG_SECURE` in the app and in the lock overlay, and hidden recents screenshots in the app. `setHideOverlayWindows(true)` and `setRecentsScreenshotEnabled(false)` are applied in `MainActivity` only, not in the overlay (1.5.5 README correction).
- **Lock screen in an Accessibility overlay.** The lock UI moved from the privacy cover + activity to a `TYPE_ACCESSIBILITY_OVERLAY` window added by the accessibility service. It uses `PixelFormat.OPAQUE`, `FLAG_SECURE`, and Compose on a small manual lifecycle/saved-state owner. "Display over other apps" is no longer needed or requested. If the overlay cannot be shown, the protected app is sent home and a degraded notification is posted.
- **Code-entry hygiene.** Typed codes live in a `CharArray` and are zeroed after use. Keypad shuffling uses `SecureRandom` and unbiased Fisher-Yates, reshuffles after every wrong code, and never shows the same layout twice in a row. New codes must be at least 6 symbols and trivial codes (`000000`, `123456`, `121212`, repeats) are blocked.
- **Stronger KDF and versioning.** New locks use PBKDF2-HMAC-SHA256 with 600,000 iterations and `kdfVersion` 2. Locks keep their stored parameters, old locks still verify, and they are re-hashed with a new salt on the next successful unlock.
- **Recovery code and service alerts.** Setup shows a one-time 16-character Base32 recovery code (80 bits); only its hash is stored. It can reset a forgotten owner code. Turning the accessibility service off posts a high-priority notification (with runtime notification permission request). On service connect, the foreground app is locked immediately. A small in-memory log of wrong codes is shown after the next successful owner unlock.
- **Minified release build.** Release uses R8 with `isMinifyEnabled = true`, `isShrinkResources = true`, `isDebuggable = false`, and rules that strip `Log.v/d/i`. The debug build still works.

### Earlier features kept

- **Step-by-step setup guide in Setup.** The **How to set up** card now has five steps for Accessibility only, including **Allow restricted settings** for sideloaded apps on Android 13 and newer. It starts open while Accessibility is off and folds with **Hide steps**. Restricted-settings and service-not-connected hints are kept.
- **App search in the lock editor and on the Apps tab.** Live filter by app name or package name, case-insensitive, with a clear button. Checkboxes and counts work while filtered.
- **Several locks at once.** Each lock has its own name, code, symbol set, code length, keypad mode and layout. One lock can cover one app or several apps. Unlocking an app unlocks that app only.
- **Edit without resetting the code.** Rename a lock, change its apps, keypad mode or manual layout without entering a new code. Changing the symbol set or code length requires a new code.
- **Manual keypad layout editor.** Tap two keys to swap them, live preview, **Shuffle once**, **Reset to default**.

### Keypad modes

- **Shuffle every key** (default): a new random key order after every tap. Strongest defense against video and thumb-tracking attacks.
- **Shuffle per attempt**: a new random key order when the lock opens and after each wrong code. Keys stay in place while you type, so repeated digits in a single entry still hit the same spot.
- **Manual fixed layout**: arrange the keys once. The same layout is used on every unlock. Vulnerable to video attacks even when the screen is hidden.

### Codes and symbols

- Preset **Digits**: `0123456789`
- Preset **Letters + digits**: `ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789`
- **Custom**: pick up to 48 symbols from digits, uppercase letters, lowercase letters and symbols: `!@#$%^&*()-_=+[]{};:,.?/<>`
- New codes must be 6 to 12 symbols and must not be trivial. Older locks with 4 or 5 symbols still work and can be edited without changing the code. A strength hint shows the approximate entropy.
- The owner code is 6 digits. The same trivial-code rule applies.

### Lockout after wrong codes

The attempt is counted and saved to disk **before** the code is checked. The counter is kept per lock and is not reset by time or by an app restart. Only a correct code (or a recovery reset) clears it.

| Wrong codes | Delay before the next try |
| --- | --- |
| 1–4 | No delay |
| 5–6 | 30 seconds |
| 7–8 | 60 seconds |
| 9–11 | 5 minutes |
| 12–19 | 15 minutes |
| 20–29 | 1 hour |
| 30 or more | 6 hours |

Each saved record stores the elapsedRealtime value when it was written. After a reboot, a lock that was in a lockout window applies the full penalty for its current attempt count again. A reboot is detected when the boot count changes, when the elapsed clock goes backwards, or when the saved remaining time is longer than the policy maximum. The remaining delay is always capped at the policy maximum. During a lockout the keypad is disabled and shows a countdown.

### Session unlock and privacy

- **Owner session.** The Permuta app is locked by the owner code. The session lasts 60 seconds without activity in memory, extends on touch, and clears on background or screen off.
- **Session unlock per app.** A correct code unlocks that app only while it stays in front. Switching to another app (including Permuta), locking the screen, or disabling the service locks it again.
- **Lock when the screen locks.** Turning the screen off clears the unlock session and the overlay lock. When the phone is unlocked again, Permuta checks the app in front immediately and retries every 250 ms for up to 3 seconds while the front window is null or transient. It shows the lock screen if needed.
- **Tied to the app in front.** While a lock is shown, window events from other packages (Assistants, edge panels, permission dialogs, split-screen changes) are checked against the real top application window. The lock stays while the target app is still in front and is dropped only when another app is really in front.
- **Fail closed.** If the vault is unreadable or the overlay cannot be shown, protected apps are sent to the home screen with `GLOBAL_ACTION_HOME` first and a notification is posted. A shown overlay is hidden only after the front app changes; if HOME is blocked, the lock stays.
- **Tamper guard.** Settings, installer, store, Play Protect and OEM security screens that show Permuta's label ask for the owner code. The guard also checks throttled window content changes while a guarded package is in front. It is best effort.
- **Panic-style action.** **Lock all apps now** on the Setup screen ends the current unlock session.
- **Appearance.** Light and dark Material 3 themes, with System / Light / Dark in Setup.
- **No network code at all.** No Internet permission, no analytics, no ads, no accounts, no WebView.

## Screens

- **Owner gate** - shown before the app UI. On first run you create a 6-digit owner code and save the one-time recovery code. Later launches show the scrambled keypad with the owner lockout countdown, plus **Forgot owner code?** for recovery reset.
- **Apps** - a protection banner, search field, and the list of installed launchable apps. Settings, installers, app stores and OEM security apps are skipped (the tamper guard handles them). Each row has a switch and a lock chip.
- **Locks** - lock cards with **New lock**, **Edit** and **Delete**. Edit and delete still ask for the lock's current code first.
- **Lock wizard** - name and apps, symbol set and length (minimum 6 for a new code), keypad mode, manual layout, and the new code with confirmation.
- **Setup** - the five-step "How to set up" guide (Accessibility only), Accessibility and Battery optimization cards with hints, **Lock all apps now**, theme choice, and a short security summary.
- **Lock overlay** - the same full-screen lock UI (lock name, dots, scrambled keypad, Delete, wrong-code and lockout line). It runs in a `TYPE_ACCESSIBILITY_OVERLAY` window with `FLAG_SECURE`. Back or Cancel sends the phone home with `GLOBAL_ACTION_HOME` first and hides the overlay only after the front app changes.

## How it works

1. **`AppLockAccessibilityService`** listens for `TYPE_WINDOW_STATE_CHANGED` events. It also receives `TYPE_WINDOW_CONTENT_CHANGED` events, which are used only for the throttled tamper check (at most one check per 400 ms while a guarded package is in front). It ignores System UI and input methods. There is no polling loop.
2. The service looks up the app in **`LockStore`**. If the app has a lock and is not the currently unlocked package, it shows the lock in a **`LockOverlayHost`** window (`TYPE_ACCESSIBILITY_OVERLAY`, opaque, `FLAG_SECURE`) with Compose on a manual `LifecycleOwner`, `SavedStateRegistryOwner` and `ViewModelStoreOwner`. Each overlay remembers its target package. While the overlay is up, a foreground change to another app is first checked against the real top application window (`windows` topmost `TYPE_APPLICATION` window, with `rootInActiveWindow` as fallback). The lock stays if the target is still in front or the front window cannot be read; only a different, real front app drops the lock and is evaluated. After a correct code, the service reads the app in front again and unlocks only if it matches the lock target. If the window cannot be added, it sends the app home and posts a notification.
3. For the tamper-guard packages (`TamperGuardPackages`: Settings, installers, permission controller, Play Store, Google Play services (`com.google.android.gms`) for Play Protect, and common OEM security, app-management, installer and app-store packages from Samsung, Xiaomi/MIUI, OPPO/OnePlus/Realme, Huawei/Honor, vivo and others), the service checks whether the active window shows Permuta's localized app label with `findAccessibilityNodeInfosByText`. If it does, the admin lock overlay appears with the tamper note. Root lookup retries every 250 ms for up to 2 seconds; when the window exists but the label is not rendered yet, checks repeat for the first second, and content-change events keep checking after that. A wrong code or Cancel sends the user home. If the vault is unreadable, pages that show Permuta's label are sent home without an overlay, and other Settings pages stay usable. The list is best effort, and launchers are not in it (see the skip list).
4. **`CodeCheckPane`** records the attempt with **`LockoutTracker.beginAttempt`** (synchronous `SharedPreferences.commit`) before calling the verifier off the main thread. A correct code clears the count. A wrong code clears the input, shakes, reshuffles the automatic keypad (never the same order twice) and starts or continues the lockout countdown.
5. **`LockStore.verify`** uses PBKDF2-HMAC-SHA256 with the lock's stored salt, hash, iteration count and KDF version, and compares with `MessageDigest.isEqual`. If the lock uses old parameters, it is re-hashed with 600,000 iterations and version 2 on success.
6. **`VaultCipher`** encrypts the vault JSON with AES-256-GCM using an Android Keystore key. Encryption failure throws and never writes plaintext. Decryption accepts only `ks1:` values and classifies failures: a missing key, bad GCM tag or padding, an unrecoverable key, or damaged JSON is permanent; other Keystore/provider errors are retryable. `LockStore` retries retryable failures 3 times with a 250 ms delay before it enters the Unreadable state, and refuses writes in that state.
7. The unlock is in memory only. A new non-system package (including Permuta's own UI) clears the session. `ACTION_SCREEN_OFF` clears the session and the overlay. After screen-on or user-present, the service checks the app in front immediately and retries for up to 3 seconds while the result is null or transient. Going home uses `performGlobalAction(GLOBAL_ACTION_HOME)` first; the overlay is hidden only after the front app changes. On service connect, it locks the current foreground app immediately. `onUnbind` posts a high-priority "protection is off" notification.

### Skip list

These are never offered for locking: Permuta itself, System UI, every installed launcher (`CATEGORY_HOME`), the default dialer (`ACTION_DIAL`), `com.android.phone`, `com.android.emergency` and every package in `TamperGuardPackages` (Settings, installers, permission controller, app stores, Google Play services/Play Protect and common OEM security and app-management packages). Those packages are handled by the tamper guard; in 1.5.3 and older, assigning Settings or Play Store a normal app lock did nothing. App discovery uses a `<queries>` block. **No `QUERY_ALL_PACKAGES` permission is requested.**

Launchers are skipped in the app list but are not added to `TamperGuardPackages`: a launcher shows Permuta's label on the home screen and in the app list, so a label check on a launcher would lock the home screen.

## Privacy and security model

- **Owner/admin code:** a `LockProfile` flagged `admin`, created on first run, protects the app UI. `AuthSession` holds a 60-second sliding idle session in memory (extended by touch while valid). `LockStore.assign`, `deleteLock` and `saveLock` require it, except on first run and for new unassigned apps (adding protection is allowed; removing or changing existing assignments is not).
- **Stored codes:** PBKDF2-HMAC-SHA256, 600,000 iterations for new locks, 256-bit output, 16-byte random salt from `SecureRandom`, one salt, hash, iteration count and `kdfVersion` per lock. Old 210,000-iteration locks verify and upgrade on the next correct unlock. Plain codes are never written to disk and never logged. Typed codes use `CharArray` and are zeroed after use.
- **Encrypted vault:** all locks, assignments, the recovery verifier and the wrong-code log are one JSON value in private `SharedPreferences`, encrypted with AES-256-GCM from Android Keystore (`scramblelock_vault_v1`). There is no plaintext fallback. Decryption only reads an existing Keystore key and never creates a new one, so a lost key is reported as unreadable instead of being silently replaced. The old `plain:` format is migrated once and then refused.
- **Fail-closed vault:** permanent decrypt failures (missing key, `AEADBadTagException`, bad padding, `UnrecoverableKeyException`, bad format) and damaged or missing vault entries enter `UNREADABLE` at once. Retryable Keystore/provider errors are retried 3 times with a 250 ms delay first. In `UNREADABLE`, the store refuses all writes (never overwrites the vault), keeps a plaintext list of protected package names, sends those apps home and posts one notification. While the keyguard is locked, decrypt failure means "retry later". The unreadable vault screen offers Retry and a hold-to-confirm **Hold to erase Permuta data** button. Settings stays usable except for pages that show Permuta's label.
- **Lockout:** saved before verification, per lock, using elapsedRealtime plus `BOOT_COUNT` and a saved write time. A reboot (boot count changed, elapsed clock went backwards, or remaining time longer than the policy maximum) reapplies the full penalty. Remaining time is capped at the policy maximum. Up to 6 hours.
- **Keypad:** `SecureRandom` Fisher-Yates. Automatic mode reshuffles when a lock opens and after each wrong code and avoids repeating the same layout. Keys do not reshuffle after each key press.
- **Recovery code:** 16 Base32 characters from 10 random bytes (80 bits), shown once at setup and after reset. Only its PBKDF2 hash is stored. It resets the owner code. The admin lock is saved only after the owner taps **I wrote it down**, so a screen timeout or return to the app does not hide an unconfirmed recovery code. The same rule applies to a recovery reset. PBKDF2 verification runs outside the store lock. Recovery attempts share the persistent lockout delay (5 free attempts, then growing delays). The reset requires a one-shot in-memory token issued by a successful check. The recovery code field is masked, uses the password keyboard type and disables autocorrect.
- **Tamper guard:** no device admin. Uses accessibility window text lookup only for `TamperGuardPackages` and Permuta's own label, on window changes and throttled content changes. Settings, installers, stores, Play Protect and OEM security screens that do not show Permuta's label are left alone when the vault is readable. When the vault is unreadable, pages that show the label are sent home. The list is best effort; launchers are not guarded because they show Permuta's label on the home screen.
- **Lock screen protection:** `FLAG_SECURE` on MainActivity and the overlay, `filterTouchesWhenObscured` in the app and overlay, accessibility data sensitivity on Android 14+. `setHideOverlayWindows(true)` on Android 12+ and `setRecentsScreenshotEnabled(false)` on Android 13+ are applied in `MainActivity` only, so they protect Permuta's app screens, not the overlay. The overlay is opaque and uses `FLAG_SECURE`. `FLAG_SECURE` protects Permuta's own screens only; it does not block screenshots or screen recording of protected apps.
- **Notifications:** security alerts use `VISIBILITY_PRIVATE`, so the lock screen hides their text. They still appear on the lock screen without details.
- **No network permission.** The manifest requests only:
  - `HIDE_OVERLAY_WINDOWS` (Android 12+; blocks other overlays over the app and lock screen)
  - `POST_NOTIFICATIONS` (Android 13+; runtime request for security alerts)
  - `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (optional battery exemption dialog; Permuta is sideload-only and this permission would need a Play policy declaration)
  - AndroidX adds one app-private signature permission, `io.github.illiadol.scramblelock.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, in the merged manifest. It grants no access to other apps or the network.
  - `SYSTEM_ALERT_WINDOW` ("Display over other apps") is **not** requested and not needed.
- **No logs of codes or app contents.** There is no analytics, crash reporting, advertising or telemetry library. No WebView is used.
- **Accessibility scope:** `canRetrieveWindowContent="true"` and `flagRetrieveInteractiveWindows` are set because Android needs them for `rootInActiveWindow`, the window list used to tie a lock to the app in front, and `findAccessibilityNodeInfosByText`. The service reads the foreground package name, and the window text check is limited to `TamperGuardPackages` and the app's own label. It does not store screen content. `android:isAccessibilityTool` is left at its default `false`: Permuta is an app locker, not a disability accessibility tool, and declaring `true` would misstate the service to the system. The overlay works with the default `false` value.
- **Components:** `MainActivity` is the only activity. The accessibility service is exported with `BIND_ACCESSIBILITY_SERVICE`, as Android requires. AndroidX adds a non-exported `androidx.startup.InitializationProvider` (EmojiCompat, ProcessLifecycle and ProfileInstaller initializers) and an exported `androidx.profileinstaller.ProfileInstallReceiver` protected by the system-only `android.permission.DUMP` permission; neither adds app permissions or network access. `allowBackup=false`, `fullBackupContent=false` and data-extraction rules exclude cloud backup and device transfer.
- **Release build:** `isMinifyEnabled=true`, `isShrinkResources=true`, `isDebuggable=false`, proguard rules strip `Log.v/d/i`.
- **Recovery and logs:** the owner code can be reset with the recovery code. A small list of wrong attempts is stored in the encrypted vault and shown after the next successful owner unlock. The log holds lock names and timestamps only, never codes. [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) lists the libraries that ship in the APK.

### Upgrading

- **From 1.5.3 and newer (including 1.5.4 and 1.5.5):** install the new APK over the old one. Builds from 1.5.3 onward use the permanent Permuta release key, so Android accepts in-place updates. Locks, codes, layouts and app assignments are kept. 1.5.3 is superseded by 1.5.5; do not stay on 1.5.3.
- **From 1.5.2 (test build):** 1.5.2 was a test build signed with a test key, not the permanent release key. Android rejects an in-place update from a different signing key. Uninstall 1.5.2 first. Uninstalling erases its locks, codes and assignments. Then install 1.5.5 and set it up again. The 1.5.2 and 1.5.3 APKs are no longer stored in this repository; use GitHub Releases.
- **From 1.5.1 and older (test builds):** the same rule applies: uninstall the old build first, then install 1.5.5. Builds before 1.5.3 were signed with test keys, so they cannot update in place to the permanent-key build.
- **Data migration inside the app:** existing locks keep their stored PBKDF2 parameters and are re-hashed on the next correct unlock. Because 1.3.0 had no owner lock, the first launch after installing a compatible build asks you to create the 6-digit owner code and shows the recovery code once. An old `plain:` vault (if any) is migrated once into the Keystore-encrypted format. Version 1.0.0 data is migrated into a lock named **My lock** as before. If a stored vault entry is damaged, the vault becomes unreadable (fail closed) instead of losing that entry.

### What it does not protect against

Permuta is an early-release deterrent against casual access and shoulder-surfing on a phone that is already unlocked. It is not a security boundary.

- **Not a sandbox or encryption.** It does not encrypt the protected app's data. Someone who knows the device PIN or password, uses ADB or root, starts the phone in Safe Mode, clears Permuta's data or disables Accessibility can still enter protected apps. Use the phone's own lock screen and encryption for real security.
- **Settings and uninstall.** The tamper guard can block Settings pages and uninstall prompts that show Permuta's label. To recover from a lost owner code and recovery code, use Safe Mode (on most phones, third-party apps and their Accessibility services do not run there), then clear Permuta's storage or uninstall it in Settings and restart normally. Or enable USB debugging and run `adb shell pm clear io.github.illiadol.scramblelock` (or `adb uninstall io.github.illiadol.scramblelock`). These actions erase all locks and app assignments.
- **Unreadable vault:** if the vault cannot be read, protected apps go home and Settings pages that show Permuta's label are blocked. The vault error screen has a hold-to-confirm **Hold to erase Permuta data** button. Safe Mode and ADB also work. Settings pages that do not show Permuta's label stay usable.
- **Recents thumbnails and notifications:** Permuta cannot set `FLAG_SECURE` on another app or hide its notifications. A protected app's own thumbnail in the recent-apps view may show its last screen, and its notification text stays visible.
- **Screenshots and screen recording:** `FLAG_SECURE` applies only to Permuta's own screens: the app UI and the lock overlay. You can still screenshot or record a protected app after you unlock it.
- **Shoulder surfing and cameras:** a camera that sees your screen once can map where your fingers tap. Shuffling on the next open makes that map less useful, but it does not stop someone who knows the code or watches each entry. The default keypad does not reshuffle after each key press.
- **Brief content flash:** Android reports the app's window change when the app opens. The protected app screen can be visible for a short moment before the lock overlay covers it.
- **Offline guessing:** if someone extracts stored hashes from a rooted device, a short code can be brute-forced offline. 600,000 PBKDF2 iterations make each guess slower. The strength hint helps you pick a longer code.
- **Owner code is 6 digits.** With the persistent lockout it resists on-device guessing; it is not a high-entropy disk-level secret. The recovery code is 80 bits.
- **Tamper guard scope:** it depends on the accessibility window text check and on Settings showing the app label. A custom ROM or a screen that does not expose the text may not match. The window check covers the packages in `TamperGuardPackages` only, and that list is best effort. Google Play services (`com.google.android.gms`) is included for Play Protect, but Play Protect screens vary by version. Launchers are not label-guarded because they show Permuta's label on the home screen.
- **Keystore reset / lost recovery code:** clearing app data or uninstalling removes the Keystore key and encrypted vault. Decryption never creates a new key, so if the key is lost the vault is reported as unreadable instead of being replaced. If the recovery code is lost and the owner code is forgotten, the only reset is the recovery steps above (hold-to-erase on the vault screen, Safe Mode or ADB), which erases all locks.
- **OEM background limits:** some phone makers block background services or kill accessibility services aggressively. Keep battery optimization off and allow autostart for Permuta if your phone has such a setting.
- **OEM window events and HOME limits:** 1.5.5 rechecks the real top application window before dropping a lock and retries the screen-unlock relock for up to 3 seconds, then fails closed. This was not verified on OEM phones, and a ROM that hides the front app window for a longer time can still delay a lock.
- **Keystore HMAC verifier (optional item 8):** not added. The vault already uses a Keystore AES-GCM key, and StrongBox availability varies by phone; adding a second Keystore key did not fit simply.
- **No wipe after wrong tries, no hidden launcher icon, no device admin, no anti-debug/root detection, no biometric unlock.** These were explicitly out of scope.
- **Sideload only:** Permuta is published as signed APKs on GitHub Releases. The `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission would need a Play Store policy declaration, so a Play Store release is not planned.

## Build

### Requirements

- JDK 17
- Android SDK with **Android SDK Platform 37.2**, **Build-Tools 37.0.0** and **Platform-Tools**
- Android Studio **Rabbit 2 (2026.2.2) or newer** for AGP 9.5.3, or the command line only.

| Part | Version |
| --- | --- |
| Android Gradle Plugin | 9.5.3 (built-in Kotlin) |
| Gradle | 9.9.4 (wrapper included) |
| Compose compiler plugin | 2.2.10 (matches AGP's built-in Kotlin) |
| Compose BOM | 2026.12.00 (Compose 1.13.1, Material 3 1.5.0) |
| compileSdk | 37, minor API 2 (`minorApiLevel = 2`) |
| targetSdk | 37 |
| minSdk | 29 |
| Java/Kotlin bytecode target | 17 |

### Build from the command line

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk      # must contain platforms/android-37.2 and build-tools/37.0.0
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew testDebugUnitTest
```

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release APK: `app/build/outputs/apk/release/app-release.apk`

**Release signing:** the release build signs with the permanent Permuta release keystore (PKCS12, alias `permuta`, certificate `C=DE, O=IlliaDol, CN=Permuta Release`). The keystore file and its passwords are not in this repository. Set these environment variables before you run `assembleRelease`:

- `PERMUTA_RELEASE_STORE_FILE`: path to `permuta-release.p12`.
- `PERMUTA_RELEASE_STORE_PASSWORD`: keystore password.
- `PERMUTA_RELEASE_KEY_PASSWORD`: key password (optional if it equals the store password).
- `PERMUTA_RELEASE_KEY_ALIAS`: key alias (optional, default `permuta`).

`assembleRelease` fails with a clear error if the keystore is not configured. Verify a release APK with `apksigner verify --print-certs`; the signer certificate SHA-256 fingerprint must be `49:0F:15:33:55:08:B4:16:85:C6:78:71:D4:7C:F1:F5:B6:95:31:0C:DF:F6:4D:91:C2:CC:5E:F8:CA:55:D0:8B`.

### Build in Android Studio on Windows

1. Install the latest stable Android Studio. Use its bundled JDK 17.
2. Open **Tools > SDK Manager**. Install **Android SDK Platform 37.2**, **Android SDK Build-Tools 37.0.0** and **Android SDK Platform-Tools**.
3. Open the project folder and let Gradle sync.
4. Build with **Build > Build App Bundle(s) / APK(s) > Build APK(s)**, or run `gradlew.bat assembleDebug` / `gradlew.bat assembleRelease`.

If Android Studio asks about the JDK, choose **Gradle JDK > Embedded JDK (17)** or another JDK 17.

### Verified build status

Built and tested in a Linux cloud workspace with JDK 17, Android SDK Platform 37.2, Build-Tools 37.0.0 and Gradle 9.9.4:

- `./gradlew testDebugUnitTest` -> **44 tests passed**, 0 failed, 0 skipped: 5 shuffle/charset/strength, 4 PBKDF2 hashing, 6 keypad layouts, 7 lockout policy/persistence/reboot/clock-cap, 5 verifier versioning/recovery/trivial-code rules, 7 strict vault parser (including a 1.5.3-format vault fixture), 3 decrypt failure classification, 4 overlay foreground decision, 3 sliding owner session. Unit tests also use the test-only `org.json` library; it is not in the APK.
- `./gradlew assembleDebug` -> **BUILD SUCCESSFUL**. Debug APK: `app/build/outputs/apk/debug/app-debug.apk`, 34,620,733 bytes (about 33.0 MiB), APK Signature Scheme v2, debug key. SHA-256: `ffcba5c0039fa33bbd438357b957f8be46f7c65275714267608f0d3e19ffe751`. Local copy: `dist/Permuta-1.5.5-debug.apk`.
- `./gradlew compileReleaseKotlin` -> **BUILD SUCCESSFUL**. The full release build with R8 minification and resource shrinking runs in the GitHub Actions Release workflow. The local workspace does not hold the permanent release keystore, so the public v1.5.5 APK is built and signed by that workflow with the repository secrets. The asset is `Permuta-1.5.5-release.apk` on the `v1.5.5` GitHub Release, with a `Permuta-1.5.5-release.apk.sha256` checksum file. Its signer certificate SHA-256 must be `49:0F:15:33:55:08:B4:16:85:C6:78:71:D4:7C:F1:F5:B6:95:31:0C:DF:F6:4D:91:C2:CC:5E:F8:CA:55:D0:8B` (RSA 4096-bit).
- Both APK types inspected with `aapt2`: package `io.github.illiadol.scramblelock`, versionCode 11, versionName 1.5.5, targetSdk 37, release not debuggable, `allowBackup=false`. Permissions: `HIDE_OVERLAY_WINDOWS`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and the AndroidX private receiver permission. No network permission and no `SYSTEM_ALERT_WINDOW`.
- Manifest components: `MainActivity` exported (launcher); accessibility service exported with `BIND_ACCESSIBILITY_SERVICE`; AndroidX `androidx.startup.InitializationProvider` (not exported) and `androidx.profileinstaller.ProfileInstallReceiver` (exported, protected by the system-only `android.permission.DUMP`). `LockActivity` was removed. The `android.settings.SETTINGS` query was removed with the "Show Settings app" filter.
- `apksigner verify` passes for the locally built debug APK and for the permanent-key release APK from the v1.5.5 workflow run (checked with `apksigner verify --print-certs` after the run). The workflow also publishes the APK SHA-256 checksum as a release asset.

**Not verified on a device:** the project was not installed or run on a real phone or emulator here. These need a real-device test: first-run owner code and recovery flow (including keeping the recovery code on screen until **I wrote it down**), owner gate sliding timeout and screen-off clearing, the accessibility overlay lock screen and its back/cancel behavior, lock overlay switching between apps and Home, keeping the overlay when Assistants, edge panels, permission dialogs or split-screen changes send foreign window events, screen-unlock relock retries on slow ROMs, `GLOBAL_ACTION_HOME` and the overlay staying when HOME is blocked, the tamper guard on Settings, installers, stores, Play Protect (`com.google.android.gms`) and OEM security apps (including the content-change checks and the first-second retry), the fail-closed vault and its retry classification, the hold-to-erase button and degraded notifications, runtime `POST_NOTIFICATIONS`, private-visibility notifications, service-off notification, reboot lockout penalty, recovery lockout countdown, default `isAccessibilityTool=false` behavior on Android 12+, overlay rendering on OEM skins, and release-build behavior after R8. The screenshots are preview renders, not device screenshots.

### Releases with GitHub Actions

The workflow at `.github/workflows/release.yml` builds, signs and publishes the release APK when you push a version tag that starts with `v` (for example `v1.5.5`). It also has a manual **Run workflow** button (`workflow_dispatch`); leave the tag input empty to use `v<versionName>`.

1. The tag must match `versionName` in `app/build.gradle.kts`. For example, tag `v1.5.5` needs `versionName = "1.5.5"` and a `versionCode` higher than the last release.
2. The workflow validates the Gradle wrapper, installs JDK 17, Android SDK Platform 37.2 and Build-Tools 37.0.0, then runs `./gradlew --no-daemon assembleRelease testDebugUnitTest`.
3. It signs the APK with the permanent Permuta release keystore, verifies it with `apksigner`, renames it to `Permuta-<version>-release.apk` (for example `Permuta-1.5.5-release.apk`), and writes `Permuta-<version>-release.apk.sha256` with `sha256sum`.
4. It creates the GitHub Release for the tag if it does not exist and uploads the APK and the `.sha256` checksum file as release assets. The workflow does not commit any APK to the repository, no APKs are stored in the repository tree, and `.gitignore` no longer whitelists `releases/*.apk`. The 1.5.2 and 1.5.3 APKs were removed from the repository tree.

Check the download with `sha256sum -c Permuta-1.5.5-release.apk.sha256` in the folder that holds both files.

The workflow pins `actions/checkout` (`3d3c42e5aac5ba805825da76410c181273ba90b1`, v7.0.1), `actions/setup-java` (`d1374f8ac74474200d16ef8ecee22c7ae7a51880`, v6.3.0) and `gradle/actions/wrapper-validation` (`e8fca55a592a1b6a1217db26eec54c8faaf5aceb`, v6.5.0) to commit SHAs. `gradle/wrapper/gradle-wrapper.properties` sets `distributionSha256Sum` for Gradle 9.9.4 (`b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b`).

Add these repository secrets in **Settings > Secrets and variables > Actions** before you push a tag:

- `PERMUTA_KEYSTORE_BASE64`: base64 of the PKCS12 release keystore `permuta-release.p12`.
- `PERMUTA_RELEASE_STORE_PASSWORD`: keystore password.
- `PERMUTA_RELEASE_KEY_PASSWORD`: key password.

The keystore is decoded to `$RUNNER_TEMP/permuta-release.p12` for the build and removed at the end of the run. The workflow uses the key alias `permuta` and the `contents: write` permission. After the release is published, check that the signer certificate SHA-256 is `49:0F:15:33:55:08:B4:16:85:C6:78:71:D4:7C:F1:F5:B6:95:31:0C:DF:F6:4D:91:C2:CC:5E:F8:CA:55:D0:8B`.

### Optional: re-render preview screenshots

Add `debugImplementation(libs.androidx.compose.ui.tooling)` to `app/build.gradle.kts` temporarily, then with the Android CLI preview pack:

```bash
cd app
android preview list
android preview render \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.LockScreenDigitsPreview \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.LockScreenLettersPreview \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.LockScreenManualLightPreview \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.ManualLayoutEditorPreview \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.AppPickerListPreview \
  --fqn io.github.illiadol.scramblelock.ui.PreviewScreensKt.SetupGuidePreview \
  --output=../build/preview-output
```

Remove the debug tooling line again before building the smaller APK. The debug tooling library is not in the default build.

## Setup guide: Accessibility only

The **Setup** tab in the app shows this guide in a **How to set up** card. Menu names can be a little different by phone brand. **Display over other apps is no longer needed.**

1. **Open App info.** Long-press the Permuta icon on the home screen or in the app list, then tap **App info**. You can also open **Settings > Apps > Permuta**.
2. **Allow restricted settings (Android 13 and newer).** On the App info screen, tap the three-dot menu at the top right, then tap **Allow restricted settings**. Your phone may ask for your PIN, pattern, password or fingerprint. If you do not see this item, skip it: the phone is older than Android 13, or Permuta came from a store.
3. **Open Accessibility settings.** Go back to Permuta and open the **Setup** tab. In the **Accessibility service** card, tap **Open Accessibility settings**.
4. **Open Permuta app lock.** On the Accessibility screen, find **Permuta app lock** (or **Permuta**) under **Downloaded apps** (or **Installed services** on some phones). Tap it.
5. **Turn it on and confirm.** Turn on **Use Permuta app lock**. Read the Android warning and tap **Allow** (or **OK** on some phones).

Menu names can be a little different by phone brand. Look for the same ideas: App info, restricted settings and Accessibility.

After the setting is on, come back to Permuta. The Accessibility card should show **Service is on**.

If Accessibility is on in Settings but the service is not connected, the Accessibility card shows a short troubleshooting hint: turn the Permuta app lock service off and on again, or restart the phone. Also turn off battery optimization and allow autostart if your phone has it.

## Install and set up on the phone

1. Copy the debug or release APK to the phone and install it. You may need to allow installation from unknown sources and confirm Android's "unsafe app blocked" prompt for a sideloaded build. For the release APK, use the asset on the GitHub Releases page (for example `Permuta-1.5.5-release.apk` on release `v1.5.5`, with its `.sha256` file) or a build you signed yourself with the permanent Permuta release key. No APKs are stored in the repository tree. If 1.5.2 or older is installed, uninstall it first (see [Upgrading](#upgrading)).
2. Open **Permuta**. First run asks you to create a **6-digit owner code** and shows a **16-character recovery code once**. Write the recovery code down. The owner code is saved only after you tap **I wrote it down**, and the recovery code stays on screen until then. After you confirm, you enter the app.
3. Choose apps to lock on the **Apps** tab and turn on their switches. On the **Locks** tab create more locks if you want different codes or keypads. New codes must be 6 to 12 symbols and must not be simple patterns like `000000`, `123456` or `121212`.
4. Open the **Setup** tab. The **How to set up** card shows the five steps above for Accessibility. Tap **Open Accessibility settings**, find **Permuta app lock**, turn on **Use Permuta app lock** and accept the Android warning with **Allow**. Come back to Permuta; the card updates to "Service is on". If the setting is greyed out, do step 2 of the setup guide and allow restricted settings first. The first time you enable the service, the tamper guard may ask for your owner code on the Settings page.
5. Optional: turn off battery optimization on the Setup tab. On phones with an **Autostart** or **Background app launch** manager, also allow Permuta there.
6. Open a locked app. The Permuta lock screen should appear over it in the Accessibility overlay with the correct lock name. Enter the code to unlock. Try a wrong code to see the shake, attempt counter and reshuffle (or fixed layout in manual mode).
7. Test two apps in the same lock: unlock the first app, then open the second app. The second app must still ask for the code.
8. Test locking the screen while a protected app is unlocked, then unlock the phone: the lock screen should appear again.
9. Close Permuta for a few seconds and reopen it: the owner code keypad must appear again.
10. Open Android Settings > Apps > Permuta while the service is on: the tamper guard should ask for the owner code. Cancel or enter a wrong code: the phone should go to the home screen.

## Troubleshooting

| Problem | What to check |
| --- | --- |
| No lock screen appears | Make sure at least one lock exists, at least one app is assigned to a lock in **Apps**, and **Setup** shows "Service is on". If the Accessibility card shows a service-not-connected hint, follow it. |
| Accessibility is greyed out | On Android 13 and newer, a sideloaded app can be blocked until you allow restricted settings. Long-press the Permuta icon, tap **App info**, open the three-dot menu at the top right, tap **Allow restricted settings**, then try again. |
| "Allow restricted settings" is missing from the three-dot menu | Skip it. The phone is older than Android 13, or Permuta came from an app store. |
| Setup shows Accessibility is on, but no lock screen appears | Turn **Permuta app lock** off and on again in Accessibility settings, or restart the phone. Turn off battery optimization and allow autostart if available. Check for a "could not show a lock" notification: if the overlay failed, Permuta sends the app home on purpose. |
| I forgot my owner code | Tap **Forgot owner code?** on the owner gate and enter the 16-character recovery code you saved at setup. You can then set a new owner code and get a new recovery code. |
| I lost the recovery code too | There is no other recovery. The tamper guard can block the Settings pages you need. Use one of these: (1) open Permuta while the vault error screen is shown and hold **Hold to erase Permuta data** for 3 seconds; (2) restart in Safe Mode, then open Settings > Apps > Permuta and clear storage or uninstall it, then restart normally; (3) with USB debugging on, run `adb shell pm clear io.github.illiadol.scramblelock` or `adb uninstall io.github.illiadol.scramblelock`. All of these erase all locks, codes and app assignments. |
| Cannot install 1.5.3 or newer over 1.5.2 | 1.5.2 was a test build with a different signing key. Uninstall 1.5.2 first, then install 1.5.5. This erases the locks, codes and assignments from 1.5.2. |
| The recovery code disappeared during setup | In 1.5.5 the owner lock is saved only after you tap **I wrote it down**. If the app closes before that, setup starts again and nothing is saved. Create the owner code again and write down the new recovery code. |
| Tamper guard asks for the owner code in Settings | Expected. It protects Permuta's App info, Accessibility service page and uninstall screens on Settings, installers, permission controller, Play Store, app stores, Play Protect and OEM security/app-management apps. Enter the owner code to continue, or go home. |
| Tamper guard does not appear on a custom screen | The guard checks whether the window shows Permuta's localized app label. Screens that do not expose that text are not matched. The guard also checks throttled content updates while a guarded package is in front. The package list is best effort; launchers are not guarded because they show Permuta's label on the home screen. |
| "Lock vault cannot be read" screen or notification | The encrypted vault could not be decrypted, or a stored entry is damaged. Permanent errors fail closed at once; Keystore availability errors retry 3 times with a 250 ms delay first. Permuta does not reset the vault. Protected apps stay blocked. Tap **Retry** after unlocking the phone. If it still fails, you can hold **Hold to erase Permuta data** for 3 seconds on the error screen, or use Safe Mode or `adb shell pm clear io.github.illiadol.scramblelock`. Settings stays usable except for pages that show Permuta's label. |
| Lock screen is gone after the service restarts | The service locks the foreground app again when it connects. If you are in a protected app, the lock screen should return immediately. |
| Lock screen appears over Settings while enabling Accessibility | The tamper guard protects the Accessibility service page. Enter the owner code to dismiss it. |
| Lock screen appears late or not at all on some apps | Turn off battery optimization. Check the phone's Autostart / background launch settings. Some OEM skins block accessibility overlays. |
| The Settings app or Play Store is not in the Apps list | That is intended. They are handled by the tamper guard, not by a normal app lock. Older builds offered a **Show Settings app** filter that did not lock Settings; it was removed in 1.5.4. |
| A launcher or the Phone dialer is not in the list | That is intended. Launchers, the default dialer, System UI and Permuta are always skipped. |
| Wrong code, but keypad order stays the same | The lock is in **Manual fixed layout** mode. Edit the lock to change its keypad mode. The default automatic mode reshuffles when the lock opens and after each wrong code and never repeats the same order twice in a row. |
| The keypad is disabled and a countdown is shown | Too many wrong codes for that lock. Wait for the countdown to end. The delay grows up to 6 hours. Restarting the app does not clear it; a reboot reapplies the full penalty. |
| I changed the symbols or length and must enter a new code | A code is made of symbols from the old set, so a new code is required. Renaming, changing apps, changing the keypad mode or editing the manual layout keeps the old code. |
| New code is rejected | New codes must be at least 6 symbols and must not be all the same, a straight run in keypad order (`123456`), or a repeated block (`121212`). |
| I cannot change locks after a while | The owner session lasts 60 seconds without activity and extends when you touch the app. It clears when you leave the app or turn off the screen. Close and reopen Permuta and enter the owner code again. |
| The app asks for notification permission on first run | Android 13+ needs it for security alerts (service turned off, lock could not be shown, vault unreadable). You can deny it; alerts are then silent. |
| Build fails with "requires compileSdk 37.1 or later" | Install **Android SDK Platform 37.2** and let Gradle sync again. |
| Build fails with an Android SDK location not found | Open the project in Android Studio so it creates `local.properties`, or set `ANDROID_HOME` to your SDK folder. |
| Build fails with an unsupported Java version | Set `JAVA_HOME` to JDK 17 or use Android Studio's embedded JDK 17. |
| `./gradlew` says permission denied on Linux/macOS | Run `chmod +x gradlew`. |

## Project layout

```text
app/src/main/java/io/github/illiadol/scramblelock/
  MainActivity.kt                  Main app entry point, FLAG_SECURE, owner gate host
  data/
    AppRepository.kt               Launcher app list, icons, skip list and TamperGuardPackages
    AppSearch.kt                   Shared case-insensitive app name/package filter
    LockProfile.kt                 Lock profile, presets, keypad modes, admin flag, kdfVersion
    LockStore.kt                   Fail-closed encrypted vault, admin lock, recovery token, failed-attempt log, decrypt retries
    SettingsStore.kt               Theme mode and notification permission flag
    VaultCipher.kt                 Keystore AES-256-GCM encryption/decryption, failure classification, key delete, legacy plain migration
    VaultParser.kt                 Strict pure-Kotlin vault JSON parser (1.5.3 and 1.5.4+ formats)
  keypad/
    KeypadLayouts.kt               Fixed layout validation, swap, one-time shuffle
    Scramble.kt                    SecureRandom Fisher-Yates shuffle, avoid-repeat, strength hint
    SymbolSets.kt                  Digits, letters, symbols and limits
  lock/
    AppLockAccessibilityService.kt Foreground detection, overlay target check, relock retries, GLOBAL_ACTION_HOME, tamper guard, fail-closed
    LockOverlayHost.kt             TYPE_ACCESSIBILITY_OVERLAY Compose host and owners
    LockState.kt                   In-memory unlock/tamper session and service flag
    LockoutTracker.kt              Persistent write-ahead lockout engine, write-time/boot-count reboot logic
    OverlayPolicy.kt               Pure decision: keep an overlay or drop it for a new front app
    PermissionStatus.kt            Accessibility, battery and restricted-settings checks
  notifications/
    Notifications.kt               High-priority local security alerts
  security/
    AuthSession.kt                 60-second sliding idle owner session (extends on touch)
    CodeHasher.kt                  PBKDF2-HMAC-SHA256, 600k iterations, KDF versions, CharArray input
    CodePolicy.kt                  Minimum new-code length and trivial-code rules
    RecoveryCode.kt                16-char Base32 recovery code (80 bits)
  ui/
    ScrambleLockApp.kt             Root scaffold and bottom navigation
    PreviewScreens.kt              Compose previews for README images
    components/                    Code entry, keypad, layout editor, app picker and search, strength hint
    screens/                       AdminGate, Apps, Locks, LockWizard, Setup, SetupGuide, LockScreen
    theme/                         Material 3 light/dark palettes and icons
app/src/test/                      Unit tests for shuffle, layouts, lockout persistence/reboot/clock-cap, hashing, verifier versioning, vault parser (incl. 1.5.3 fixture), decrypt failure classification, overlay policy and sliding owner session
THIRD-PARTY-NOTICES.md             Third-party library notices and Apache 2.0 license text
docs/screenshots/                  Preview-rendered PNG screenshots
dist/                              Local APK copies (ignored by git): 1.5.5 debug; release APKs come only from GitHub Releases
```

## License

MIT. See [LICENSE](LICENSE). Third-party libraries are listed with their licenses in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
