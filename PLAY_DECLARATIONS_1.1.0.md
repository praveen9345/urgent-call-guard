# Play Console declarations — UrgentCall 1.1.0 (versionCode 30)

Prepared 2026-12-28. Paste-ready texts for App content / declarations.

## Foreground service (specialUse) — declaration
Type: specialUse. Subtype (already in manifest PROPERTY_SPECIAL_USE_FGS_SUBTYPE):
"Keeps missed-call protection running so repeated urgent calls ring loud when the phone is on Silent and the app is closed"

Justification text:
UrgentCall's only function is to detect repeated missed calls while the phone is on Silent/Vibrate and turn the ringer back to Normal so the next (3rd) call rings loud. This must work when the app is closed and the screen is locked; if the process is killed, urgent calls are missed silently, which defeats the app's core purpose. The foreground service runs only while the user has protection switched ON, shows a persistent low-key "Protection is ON" notification, stops immediately when protection is switched OFF, and does no network or data collection. No other FGS type fits: the app is not a dialer/telecom app (phoneCall type requires the default dialer role, which we must not take), and detection is via the notification listener, not media/location/health.

Video/demo note for review: enable protection, put phone on Silent, close the app, call the phone twice from another phone and let both ring out missed; the urgent alert fires, ringer returns to Normal, and the 3rd call rings loud.

## Battery optimization exemption (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
Core-function justification:
UrgentCall must detect repeated missed calls in the background at any time, including when the app is closed, to ring loud for urgent callers. If Android battery optimization puts the app to sleep, missed-call detection stops and the core feature fails silently. The exemption is requested during setup with a plain explanation ("Allow UrgentCall to work in background, so urgent calls never miss when the app is closed"), setup cannot finish without it so the user is never falsely shown as protected, and the app does no background network, sync, or data collection. This is the app's single core function, not a convenience.

## Notification listener (NotificationListenerService)
Use declaration:
The notification listener is used solely to detect missed-call notifications from the phone dialer and user-selected calling apps (WhatsApp, WhatsApp Business, Viber, Telegram, Signal, Messenger, etc.) so repeated missed calls can turn the ringer back on. Filtering is package/category/channel first; only missed-call notifications from apps the user selected are processed. Notification content is processed on-device only, never transmitted (the app has no INTERNET permission), phone numbers are never stored (only one-way hashes for de-duplication), and no notification data is shared with anyone.

## Do Not Disturb policy access (ACCESS_NOTIFICATION_POLICY)
Used to read and restore the exact Do Not Disturb state around an emergency: when repeated missed calls are detected, DND is lifted so the next call really rings; afterwards the previous ringer mode and DND filter are restored exactly. The app never switches DND on by itself.

## POST_NOTIFICATIONS
Used for the persistent "Protection is ON" status notification, the urgent alert when repeated missed calls are detected (with Stop/Snooze actions), and health warnings if a required permission is revoked. Requested in setup; no marketing notifications.

## Exact alarms
No SCHEDULE_EXACT_ALARM / USE_EXACT_ALARM permission is declared or requested. Restoration timing uses inexact allow-while-idle alarms with an exact-alarm attempt only if the system already grants it, falling back safely. No declaration needed.

## Data safety form
- Data collected: None.
- Data shared: None.
- The app has no INTERNET permission and works 100% offline.
- No account, no ads, no analytics/tracking SDKs.
- Phone numbers: never stored. Missed-call history is stored only on-device (time, app source, hashed caller reference for de-duplication) and can be cleared in the app. Data is not transmitted off the device.
- Data deletion: uninstalling removes all app data; history can be cleared in-app.
- Security practices: data is not transmitted; no data leaves the device.

## Target audience / content
- Target age: 18+ (general audience utility; not designed for children).
- Ads: No ads.
- Content rating: utility, no user-generated content, no violence/gambling/etc. — expect Everyone/PEGI 3.
- News app: No. COVID/health: No. Financial: No. Government: No.

## Other permissions in manifest (for review completeness)
- RECEIVE_BOOT_COMPLETED: restart protection after reboot if it was ON.
- FOREGROUND_SERVICE + FOREGROUND_SERVICE_SPECIAL_USE: see FGS declaration above.
- VIBRATE, FLASHLIGHT (normal permissions): urgent alert vibration and camera-flash signal; flash feature declared not required.
- Package visibility <queries>: only to list installed dialer/calling apps for the user's app selection; no QUERY_ALL_PACKAGES.

## Permissions NOT used (state if asked)
No INTERNET, no READ_CALL_LOG, no READ_PHONE_STATE, no READ_CONTACTS, no location, no microphone/camera recording, no SMS.
