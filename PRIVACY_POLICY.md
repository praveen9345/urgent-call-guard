# Privacy Policy — Urgent Call

**Effective Date:** November 2026  
**Application:** Urgent Call (`com.aistudio.urgentcallguard.k7m2px`)

## 1. Overview

Urgent Call is a **100% offline** Android utility that helps prevent missed urgent calls when your phone is left on Silent or Vibrate mode. Your privacy is fundamental to the app's design: **Urgent Call does not collect, transmit, sell, or share any personal data.**

## 2. Zero Internet & Zero Data Collection

- Urgent Call does **not** request the `INTERNET` permission and cannot send any data off your device.
- Urgent Call uses **no analytics, no crash-reporting SDKs, no advertising SDKs, and no cloud servers**.

## 3. Information Processed Locally on Your Device

To detect repeated missed calls from your selected call sources (such as your Phone dialer or WhatsApp) while keeping your information private:

- **Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`):** Used strictly in real time on your device to check whether an incoming status bar notification from a call source you explicitly selected represents a missed call.
  - Urgent Call **never** stores phone numbers, caller names, contact details, full notification titles, or full notification message text.
  - To prevent counting the same missed call notification twice, Urgent Call generates a one-way **SHA-256 hash** of the system notification key and discards it automatically after 24 hours.
- **Do Not Disturb / Notification Policy Access (`ACCESS_NOTIFICATION_POLICY`):** Used strictly to switch your ringer from Silent or Vibrate to Normal during an urgent repeated-call session, and to restore your previous ringer mode afterward.
- **Local Activity History & Preferences:** Stored exclusively on your device using Android Room and Jetpack DataStore (e.g., rule counts, anonymized status events, and your chosen language/settings). You can clear history at any time or choose a shorter automatic retention period in **Settings**.

## 4. Permissions Intentionally Not Requested

Urgent Call does **not** request `INTERNET`, `READ_CALL_LOG`, `READ_PHONE_STATE`, `READ_CONTACTS`, `READ_SMS`, `ACCESS_FINE_LOCATION`, or background battery-exemption popups.

## 5. Data Deletion & User Control

Because all records reside solely on your device, you have full control at all times:
- Clear all activity history from the **History** or **Settings** screen inside the app.
- Export only sanitized (non-identifying) event logs if you choose.
- Uninstall the app at any time to permanently erase all locally stored settings and history.

## 6. Children's Privacy

Urgent Call does not knowingly collect personal information from anyone, including children under 13, because no personal data leaves the device.

## 7. Changes to This Policy

If future versions introduce any change to local data handling, this policy will be updated accordingly alongside the app release.
