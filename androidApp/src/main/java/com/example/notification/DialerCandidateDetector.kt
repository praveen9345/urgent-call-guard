package com.example.notification

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.telecom.TelecomManager
import com.example.model.DialerCandidate

interface DialerDetector {
    fun findCandidateDialers(observedPackages: Set<String>): List<DialerCandidate>
    fun isPackageAvailable(packageName: String?): Boolean
    fun loadAppIcon(packageName: String): Drawable?
    fun getAppLabel(packageName: String): String?
}

class AndroidDialerCandidateDetector(
    private val context: Context
) : DialerDetector {

    private val packageManager: PackageManager = context.packageManager

    override fun findCandidateDialers(observedPackages: Set<String>): List<DialerCandidate> {
        val candidatesMap = linkedMapOf<String, DialerCandidate>()

        val systemDefaultDialer = runCatching {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecomManager?.defaultDialerPackage?.takeIf { it.isNotBlank() && it != TELECOM_FRAMEWORK_PACKAGE }
        }.getOrNull()

        if (systemDefaultDialer != null && systemDefaultDialer != context.packageName) {
            addIfEnabled(
                candidatesMap = candidatesMap,
                pkg = systemDefaultDialer,
                isSuggested = true,
                isObserved = systemDefaultDialer in observedPackages
            )
        }

        val dialIntents = listOf(Intent(Intent.ACTION_DIAL), Intent(Intent.ACTION_CALL_BUTTON))
        for (intent in dialIntents) {
            val resolvedApps = runCatching {
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrDefault(emptyList())

            for (resolveInfo in resolvedApps) {
                val pkg = resolveInfo.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || pkg == TELECOM_FRAMEWORK_PACKAGE) continue
                addIfEnabled(
                    candidatesMap = candidatesMap,
                    pkg = pkg,
                    isSuggested = pkg == systemDefaultDialer || pkg in KNOWN_DIALER_PACKAGES,
                    isObserved = pkg in observedPackages
                )
            }
        }

        for (knownPkg in KNOWN_DIALER_PACKAGES) {
            if (knownPkg in candidatesMap) continue
            addIfEnabled(
                candidatesMap = candidatesMap,
                pkg = knownPkg,
                isSuggested = systemDefaultDialer == null || knownPkg == systemDefaultDialer,
                isObserved = knownPkg in observedPackages
            )
        }

        // Known calling apps: listed only if actually installed
        // (addIfEnabled checks PackageManager), never pre-ticked except
        // WhatsApp/W4B (handled in SetupScreen).
        for (voipPkg in KNOWN_VOIP_PACKAGES) {
            addIfEnabled(
                candidatesMap = candidatesMap,
                pkg = voipPkg,
                isSuggested = false,
                isObserved = voipPkg in observedPackages,
                isVoipCallSource = true
            )
        }

        for (observedPkg in observedPackages) {
            if (observedPkg == context.packageName || observedPkg == TELECOM_FRAMEWORK_PACKAGE) continue
            val existing = candidatesMap[observedPkg]
            if (existing != null) {
                candidatesMap[observedPkg] = existing.copy(isObservedCallSource = true)
            } else {
                addIfEnabled(
                    candidatesMap = candidatesMap,
                    pkg = observedPkg,
                    isSuggested = false,
                    isObserved = true,
                    isVoipCallSource = isKnownVoipPackage(observedPkg)
                )
            }
        }

        // Only expose Telecom framework as last-resort fallback if zero real dialers were found.
        if (candidatesMap.isEmpty()) {
            addIfEnabled(
                candidatesMap = candidatesMap,
                pkg = TELECOM_FRAMEWORK_PACKAGE,
                isSuggested = false,
                isObserved = TELECOM_FRAMEWORK_PACKAGE in observedPackages
            )
        }

        val list = candidatesMap.values.toList()
        val phoneCandidates = list.filter { !it.isVoipCallSource && it.packageName != TELECOM_FRAMEWORK_PACKAGE }
        val onlyOneCrediblePhone = phoneCandidates.size == 1
        return list.map { candidate ->
            if (onlyOneCrediblePhone && !candidate.isVoipCallSource && candidate.packageName != TELECOM_FRAMEWORK_PACKAGE) {
                candidate.copy(isSuggestedDefault = true)
            } else {
                candidate
            }
        }.sortedWith(
            compareByDescending<DialerCandidate> { it.packageName == systemDefaultDialer }
                .thenByDescending { it.isSuggestedDefault }
                .thenByDescending { it.isVoipCallSource }
                .thenByDescending { isWhatsAppPackage(it.packageName) }
                .thenByDescending { it.isObservedCallSource }
                .thenBy { it.label.lowercase() }
        )
    }

    private fun addIfEnabled(
        candidatesMap: MutableMap<String, DialerCandidate>,
        pkg: String,
        isSuggested: Boolean,
        isObserved: Boolean,
        isVoipCallSource: Boolean = false
    ) {
        val existing = candidatesMap[pkg]
        if (existing != null) {
            candidatesMap[pkg] = existing.copy(
                isSuggestedDefault = existing.isSuggestedDefault || isSuggested,
                isObservedCallSource = existing.isObservedCallSource || isObserved,
                isVoipCallSource = existing.isVoipCallSource || isVoipCallSource
            )
            return
        }
        val appInfo = runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
        if (appInfo != null && appInfo.enabled) {
            val label = runCatching {
                packageManager.getApplicationLabel(appInfo).toString()
            }.getOrDefault(pkg)
            candidatesMap[pkg] = DialerCandidate(
                packageName = pkg,
                label = label,
                isSuggestedDefault = isSuggested,
                isObservedCallSource = isObserved,
                isInstalled = true,
                isVoipCallSource = isVoipCallSource
            )
        }
    }

    override fun isPackageAvailable(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            info.enabled
        }.getOrDefault(false)
    }

    override fun loadAppIcon(packageName: String): Drawable? =
        runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull()

    override fun getAppLabel(packageName: String): String? = runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrNull()

    companion object {
        const val TELECOM_FRAMEWORK_PACKAGE = "com.android.server.telecom"
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

        val WHATSAPP_PACKAGES = listOf(
            WHATSAPP_PACKAGE,
            WHATSAPP_BUSINESS_PACKAGE
        )

        fun isWhatsAppPackage(packageName: String?): Boolean =
            packageName in WHATSAPP_PACKAGES

        // Calling apps whose missed-call notifications can count, if the
        // user ticks them. Installed-only; keep in sync with the
        // <queries> packages in AndroidManifest.xml.
        val KNOWN_VOIP_PACKAGES = listOf(
            WHATSAPP_PACKAGE,
            WHATSAPP_BUSINESS_PACKAGE,
            "com.viber.voip",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thoughtcrime.securesms",
            "com.facebook.orca",
            "com.skype.raider",
            "com.google.android.apps.meetings",
            "com.google.android.apps.tachyon",
            "com.imo.android.imoim",
            "jp.naver.line.android",
            "com.tencent.mm",
            "im.thebot.messenger",
            "com.discord",
            "com.microsoft.teams"
        )

        fun isKnownVoipPackage(packageName: String?): Boolean =
            packageName in KNOWN_VOIP_PACKAGES

        val KNOWN_DIALER_PACKAGES = listOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.oneplus.dialer",
            "com.miui.contacts",
            "com.asus.contacts",
            "com.oppo.dialer",
            "com.motorola.dialer",
            "com.motorola.contacts",
            "com.motorola.incallui"
        )
    }
}
