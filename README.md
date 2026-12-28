<img width="2752" height="1536" alt="Shizutify - rootless spotify utility" src="https://github.com/user-attachments/assets/c8a08bdd-e7aa-41c7-9a25-437e5181475d" />

# Shizutify 🎵✨

![GitHub release](https://img.shields.io/github/v/release/theycallmerubik/Shizutify)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/github/license/theycallmerubik/Shizutify)
<p align="left">
  <strong>English</strong> | <a href="README.fa.md">فارسی</a>
</p>

**Automatic Ad Skipper & App Restarter via Shizuku**

Shizutify is a lightweight, open-source Android utility that automatically skips audio advertisements on media apps (like Spotify). It actively monitors incoming notifications for specific keywords or regex patterns. Upon detecting an ad, it uses **Shizuku** to forcefully close the app, launch it cleanly in the background, and seamlessly resume playback using native Android media controls—all without requiring root access or turning on your screen.

## ✨ Features

- **Instant Ad Skipping:** Kills and restarts the media app the exact moment an ad notification is posted.
- **Shizuku Powered:** Uses ADB-level privileges to execute `am force-stop` and `am start` commands efficiently.
- **Smart Background Resume:** Utilizes Android's `MediaSessionManager` and `AudioManager` to simulate hardware play button presses, resuming your music perfectly even while the device is locked.
- **Advanced Notification Filtering:** Set custom Regular Expressions (Regex) for both Notification Titles and Text, complete with case-sensitivity toggles.
- **Multi-App Support:** Select exactly which installed applications the service should monitor.
- **Modern Material You UI:** Built with Material 3 components, dynamic theming, and full System Dark Mode compatibility.

## 📸 Screenshots

| Home | Filter Rules | App Selector |
| :---: | :---: | :---: |
| <img width="1220" height="2712" alt="Home screenshot" src="https://github.com/user-attachments/assets/4300eae1-739d-409e-b41e-1985a0bfcc81" />| <img width="1220" height="2712" alt="Filter rules screenshot" src="https://github.com/user-attachments/assets/ed076c18-8098-4e36-86a0-b6719ba075e7" /> | <img width="1220" height="2712" alt="App selector screenshot" src="https://github.com/user-attachments/assets/fed9f8c2-56ec-408e-9a0c-7b288aa97d8c" /> |

## 📱 Prerequisites

1. **Android 8.0+** (API Level 26 or higher).
2. **[Shizuku](https://shizuku.rikka.app/)** must be installed and actively running on your device (can be started via Wireless Debugging, ADB, or Root).

> [!TIP]
> The official Shizuku app can sometimes stop automatically in the background. To prevent this, uninstall the original Shizuku app and install **[Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next/releases/latest)** (an actively maintained fork). Start Shizuku-Next normally, tap the **Settings** icon in the buttom-right corner, and enable **Watchdog** to keep the service running reliably.

## 🚀 Installation & Setup

1. Download the latest `Shizutify-v*.*.*.apk` from the [Releases](../../releases) tab.
2. Install the APK on your device.
3. Open **Shizutify** and tap the large toggle button to grant the required permissions:
    - **Notification Access:** Allows the app to read incoming notifications to detect ads.
    - **Shizuku Permission:** Allows the app to force-close and restart apps.
4. Set your filter rules (defaults to matching `"Advertisement"` in the notification title).
5. Select your target apps (e.g., Spotify).
6. Tap the big toggle button again so it reads **SERVICE ACTIVE**.

## 🛠️ How It Works (Technical Overview)

1. **Detection:** `AdSkipNotificationService` (a `NotificationListenerService`) intercepts notifications from your chosen apps.
2. **Validation:** The notification's title and body are evaluated against your configured Regex patterns.
3. **Execution:** If a match is found, the service triggers a Kotlin Coroutine that interfaces with `ShizukuRemoteProcess`.
4. **Restart Pipeline:**
    - Executes `am force-stop <package>` to kill the app and destroy its current ad-playing media session.
    - Executes `am start -n <component>` to cleanly cold-boot the application in the background.
    - Waits 2 seconds for the app's background services to initialize.
    - Dispatches a `KEYCODE_MEDIA_PLAY` event natively via `MediaSessionManager` and `AudioManager` to instantly resume your playlist.

## 🛡️ Privacy & Permissions

- **100% Offline:** Shizutify runs entirely on your device and does not collect, log, or transmit any personal data.
- **Local Notification Processing:** Notification titles and text are only checked in memory against your local regex rules and are immediately discarded.
- **Scoped Shizuku Usage:** Shizuku privileges are strictly used to force-stop and restart the specific media apps you select.

## ❓ Troubleshooting

- **Can't enable Notification Access (Android 13+):** Android blocks Notification Access for sideloaded APKs by default. Go to **Settings → Apps → Shizutify → tap the three-dot menu (top right) → Allow restricted settings**, then try granting Notification Access again.
- **Service stops working in the background:** Exclude Shizutify from battery optimization (**Settings → Apps → Shizutify → Battery → Unrestricted**), especially on Xiaomi (MIUI/HyperOS), Samsung, and OnePlus devices.
- **Using a non-English language:** The default `"Advertisement"` filter only matches English notifications. Update your regex filter to include your language's ad label—for example: `(?i)(advertisement|publicité|werbung|anuncio|آگهی)`.

## 💻 Building from Source

This project is built with **Kotlin** and **Gradle**.

1. Clone the repository:
   ```bash
   git clone https://github.com/theycallmerubik/Shizutify.git
   ```
2. Open the project in **Android Studio**.
3. Ensure you are using **JDK 17**.
4. Sync the project with Gradle files.
5. Build and run:
   ```bash
   ./gradlew assembleDebug
   ```

## 🤝 Contributing

Contributions, bug reports, and feature requests are welcome! Feel free to open an [issue](../../issues) or submit a pull request—especially if you have tested regex filters for other media apps.

## 🙏 Acknowledgments

- [RikkaApps](https://github.com/RikkaApps/Shizuku) for creating Shizuku.
- [rushiranpise](https://github.com/rushiranpise/Shizuku-Next) for maintaining Shizuku-Next

## 📝 License

This project is licensed under the MIT License - see the [LICENSE](https://github.com/theycallmerubik/Shizutify/blob/master/LICENSE) file for details.

---

*Disclaimer: This app is a utility for automating local device actions via Shizuku. It does not modify, hack, or alter the code of any third-party applications.*
