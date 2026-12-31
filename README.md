<div align="center">
  <img src="app/src/main/res/drawable/watchnav_logo.png" width="120" alt="WatchNav Logo" />
  <h1>WatchNav</h1>
  <p>Turn-by-turn navigation on your Nothing / CMF Watch — no root, no ADB, no subscriptions.</p>
  <p><em>Vibe coded with Claude Code.</em></p>
</div>

---

## What It Does

WatchNav bridges navigation directions from your phone to your **CMF Watch 3 Pro** (or any Nothing smartwatch). It reads the Google Maps or Waze navigation notification and forwards each direction to your watch through the **Nothing X** companion app. No API key or location permission needed.

## How It Works

```
Maps/Waze notification
  → WatchNav parses: instruction + distance + street
    → Posts its own notification
      → Nothing X forwards it → directions on your watch
```

## Features

- Alerts once when a turn is announced and once more within 200 m; other distance updates are silent
- Picks up a trip already in progress, and clears the watch when it ends
- Master on/off switch
- Live in-app monitor — see parsed directions in real time
- Trigger Test button — simulate a turn without opening Maps
- Setup checklist that flags missing access or blocked notifications, with a Reconnect button if the listener drops
- Reconnects after a reboot

## Requirements

| Requirement | Why |
|---|---|
| Android 7.0+ (API 24) | Minimum supported version |
| Google Maps or Waze | Navigation source |
| Nothing X app | Delivers notifications to watch over BT |
| CMF Watch 3 Pro / Nothing Watch | Receives the alerts |

## Setup

1. Install and open WatchNav → allow notifications
2. Tap **Grant Permissions** → enable WatchNav in Notification Access settings
   - Switch greyed out? Tap **Open App info** in WatchNav → ⋮ menu → **Allow restricted settings**, then try again
3. Open **Nothing X** → Watch Settings → Notification Options → enable **WatchNav**
4. In the same list, turn **Google Maps** and **Waze** off to avoid duplicate alerts (keep their notifications on in the phone's own settings)
5. Set Google Maps battery to **Unrestricted** (Settings → Apps → Maps → Battery)
6. *(Recommended)* Set WatchNav battery to **Unrestricted** too
7. Start navigation in Maps or Waze — directions appear on your wrist

## Limitations

- Only English directions are recognised.
- Directions are read from the Maps/Waze notification, so a change to its format can break parsing until WatchNav is updated.
- If directions stop appearing, try turning off **Live Updates** for Google Maps in Android's notification settings.

## Build

**Prerequisites:** [Android Studio](https://developer.android.com/studio) (a recent version that supports Android SDK 36.1)

```bash
git clone https://github.com/mahme05/WatchNav.git
```

1. Open Android Studio → **Open** → select the project folder
2. Let Gradle sync finish
3. Run on a phone paired with your watch

Run the tests with:

```bash
./gradlew testDebugUnitTest
```

Every push to `main` runs the navigation tests, then builds and publishes a release APK.

## Project Structure

```
app/src/main/java/com/watchnav/com/
├── MainActivity.kt             # Dashboard UI
├── NavListenerService.kt       # Listens to Maps/Waze notifications
├── NavParser.kt                # Notification text → NavDirection
├── TurnAlerts.kt               # Decides which updates buzz the watch
├── NavNotificationHelper.kt    # Notification builder + StateFlow state
├── NavDirection.kt             # Data class: instruction, distance, street, action
├── BridgeState.kt              # Master on/off switch
└── BootReceiver.kt             # Restarts listener on device boot
```

## Permissions

| Permission | Purpose |
|---|---|
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Read navigation notifications |
| `POST_NOTIFICATIONS` | Post alerts for watch forwarding |
| `RECEIVE_BOOT_COMPLETED` | Reconnect the listener after reboot |
| `QUERY_ALL_PACKAGES` | Check whether Maps, Waze and Nothing X are installed |

## Credits

Navigation detection was inspired by [copylandia/WatchNav](https://github.com/copylandia/WatchNav) (MIT).

## License

MIT
