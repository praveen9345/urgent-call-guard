package com.example.notification

import android.app.Notification
import android.content.ComponentName
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.UrgentCallGuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class MissedCallNotificationListener : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeCallKeys = ConcurrentHashMap.newKeySet<String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        val app = application as? UrgentCallGuardApp ?: return
        app.container.setListenerConnected(true)
        app.container.notifyEnvironmentChanged()
        serviceScope.launch {
            app.container.escalationEngine.onStateRecovery("NotificationListener connected")
            app.container.notifyEnvironmentChanged()
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        val app = application as? UrgentCallGuardApp ?: return
        app.container.setListenerConnected(false)
        // Motorola/battery savers can unbind the listener when the app is
        // swiped away; ask the system to rebind so protection survives.
        runCatching {
            requestRebind(ComponentName(this, MissedCallNotificationListener::class.java))
        }
        app.container.notifyEnvironmentChanged()
        serviceScope.launch {
            app.container.escalationEngine.onListenerDisconnected()
            app.container.notifyEnvironmentChanged()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val notification = sbn.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val key = sbn.key ?: "${pkg}:${sbn.id}:${sbn.postTime}"
        val flags = notification.flags
        val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isForegroundService = (flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val hasFullScreenIntent = notification.fullScreenIntent != null
        val isCallCategory = notification.category == Notification.CATEGORY_CALL ||
            notification.category == NotificationCallClassifier.CATEGORY_MISSED_CALL
        val lowerChannel = notification.channelId?.lowercase().orEmpty()
        val wasPreviouslyActive = activeCallKeys.contains(key)

        // Filter first (performance + privacy): never read title/text of
        // notifications that cannot be a missed call from a call app.
        val couldBeCall = isCallCategory ||
            lowerChannel.contains("missed") ||
            lowerChannel.contains("voip") ||
            pkg in AndroidDialerCandidateDetector.KNOWN_DIALER_PACKAGES ||
            AndroidDialerCandidateDetector.isWhatsAppPackage(pkg) ||
            wasPreviouslyActive
        if (!couldBeCall) return

        val extras = notification.extras
        val callType = if (extras != null && isCallCategory) {
            val keyName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Notification.EXTRA_CALL_TYPE
            } else {
                "android.callType"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && extras.containsKey(keyName)) {
                extras.getInt(keyName)
            } else null
        } else null

        val looksLikeActiveCall = notification.category == Notification.CATEGORY_CALL && (
            isOngoing ||
                isForegroundService ||
                hasFullScreenIntent ||
                callType in setOf(1, 2, 3)
            )
        if (looksLikeActiveCall) {
            // Repeat updates of the same ongoing call (timer ticks,
            // ~1/s on WhatsApp) carry no new information: drop before
            // reading text / running the engine pipeline. The missed
            // transition (not ongoing / missed category) still passes.
            if (wasPreviouslyActive) return
            if (activeCallKeys.size > 200) activeCallKeys.clear()
            activeCallKeys.add(key)
        }

        val title = runCatching {
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        }.getOrNull()
        val text = runCatching {
            val parts = buildList {
                extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let(::add)
                extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let(::add)
                extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let(::add)
                @Suppress("DEPRECATION")
                extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                    ?.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
                    ?.forEach(::add)
            }.distinct()
            parts.joinToString(" ").takeIf { it.isNotBlank() }
        }.getOrNull()
        val actionTitles = runCatching {
            notification.actions?.mapNotNull { it?.title?.toString() }.orEmpty()
        }.getOrDefault(emptyList())

        // Missed transition clears the active key inside the IO launch
        // below: text matching must not run on the main thread, where
        // listener callbacks are delivered (ANR risk, Android docs).

        val shouldObserveSource = pkg != AndroidDialerCandidateDetector.TELECOM_FRAMEWORK_PACKAGE && (
            isCallCategory ||
                lowerChannel.contains("missed") ||
                pkg in AndroidDialerCandidateDetector.KNOWN_DIALER_PACKAGES ||
                (AndroidDialerCandidateDetector.isWhatsAppPackage(pkg) &&
                    (isCallCategory || lowerChannel.contains("missed") || lowerChannel.contains("voip")))
            )

        val snapshot = CallNotificationSnapshot(
            notificationKey = key,
            packageName = pkg,
            postTimeMillis = sbn.postTime,
            category = notification.category,
            isOngoing = isOngoing,
            isForegroundService = isForegroundService,
            isGroupSummary = isGroupSummary,
            hasFullScreenIntent = hasFullScreenIntent,
            callType = callType,
            channelId = notification.channelId,
            tag = sbn.tag,
            title = title,
            text = text,
            actionTitles = actionTitles,
            wasPreviouslyActiveCallKey = wasPreviouslyActive && !looksLikeActiveCall,
            whenMillis = notification.`when`,
            notificationNumber = notification.number
        )

        val app = application as? UrgentCallGuardApp ?: return
        serviceScope.launch {
            if (!looksLikeActiveCall && wasPreviouslyActive &&
                (lowerChannel.contains("missed") ||
                    MissedCallTextRules.matchesMissedCall(
                        listOfNotNull(title, text).joinToString(" ")
                    ))
            ) {
                activeCallKeys.remove(key)
            }
            if (shouldObserveSource) {
                app.container.escalationEngine.observeCandidateCallPackage(pkg)
            }
            app.container.escalationEngine.processNotification(snapshot)
            app.container.notifyEnvironmentChanged()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        activeCallKeys.remove(key)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
