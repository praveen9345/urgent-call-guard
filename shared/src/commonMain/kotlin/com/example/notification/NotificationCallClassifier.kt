package com.example.notification

import com.example.model.HistoryCategory

data class CallNotificationSnapshot(
    val notificationKey: String,
    val packageName: String,
    val postTimeMillis: Long,
    val category: String?,
    val isOngoing: Boolean,
    val isForegroundService: Boolean,
    val isGroupSummary: Boolean,
    val hasFullScreenIntent: Boolean = false,
    val callType: Int? = null,
    val channelId: String? = null,
    val tag: String? = null,
    val title: String? = null,
    val text: String? = null,
    val actionTitles: List<String> = emptyList(),
    val wasPreviouslyActiveCallKey: Boolean = false,
    // Notification.when: dialers UPDATE one missed-call notification per
    // repeat call (same key, same postTime) but advance `when` and number.
    val whenMillis: Long = 0L,
    val notificationNumber: Int = 0,
    // True when the listener saw a real incoming/active call end shortly
    // before this missed-call update. Strongest repeat signal: a new call
    // really happened even if the dialer reuses key/when/number/text.
    val hadRecentActiveCall: Boolean = false
)

object MissedCallTextRules {
    private val missedCallPhrases = listOf(
        // English
        "missed call",
        "missed calls",
        "missed voice call",
        "missed voice calls",
        "missed video call",
        "missed video calls",
        "missed group voice call",
        "missed group video call",
        // VoIP apps (Viber/Telegram/Signal/Messenger) phrasings
        "you missed a call",
        "missed a call",
        "missed call from",
        "missed voice call from",
        "missed video call from",
        "unanswered call",
        "call not answered",
        // German
        "verpasster anruf",
        "verpasste anrufe",
        "verpasster sprachanruf",
        "verpasste sprachanrufe",
        "verpasster videoanruf",
        "verpasste videoanrufe",
        "entgangener anruf",
        "entgangene anrufe",
        "entgangener sprachanruf",
        "entgangene sprachanrufe",
        "entgangener videoanruf",
        "entgangene videoanrufe",
        "anruf in abwesenheit",
        // Spanish
        "llamada perdida",
        "llamadas perdidas",
        "llamada de voz perdida",
        "videollamada perdida",
        "videollamadas perdidas",
        // French
        "appel manqué",
        "appels manqués",
        "appel vocal manqué",
        "appel vidéo manqué",
        // Italian
        "chiamata persa",
        "chiamate perse",
        "chiamata vocale persa",
        "videochiamata persa",
        // Portuguese
        "chamada perdida",
        "chamadas perdidas",
        "chamada de voz perdida",
        "chamada de vídeo perdida",
        "ligação perdida",
        "ligações perdidas",
        // Dutch
        "gemiste oproep",
        "gemiste oproepen",
        "gemiste spraakoproep",
        "gemist videogesprek",
        // Polish
        "nieodebrane połączenie",
        "nieodebrane połączenia",
        "nieodebrane połączenie głosowe",
        "nieodebrane połączenie wideo",
        // Turkish
        "cevapsız arama",
        "cevapsız çağrı",
        "cevapsız sesli arama",
        "cevapsız görüntülü arama",
        // Russian
        "пропущенный вызов",
        "пропущенные вызовы",
        "пропущенный звонок",
        "пропущенные звонки",
        "пропущенный аудиозвонок",
        "пропущенный видеозвонок",
        // Ukrainian
        "пропущений виклик",
        "пропущені виклики",
        "пропущений дзвінок",
        "пропущений відеодзвінок",
        // Arabic
        "مكالمة فائتة",
        "مكالمات فائتة",
        "مكالمة صوتية فائتة",
        "مكالمة فيديو فائتة",
        // Hindi
        "मिस्ड कॉल",
        "मिस कॉल",
        "मिस्ड वॉइस कॉल",
        "मिस्ड वीडियो कॉल",
        "छूटी हुई कॉल",
        // Nepali
        "मिस्ड कल",
        "छुटेको कल",
        "छुटेका कलहरू",
        "मिस्ड भ्वाइस कल",
        "मिस्ड भिडियो कल",
        "छुटेको भ्वाइस कल",
        "छुटेको भिडियो कल",
        // Bengali
        "মিসড কল",
        "মিসড ভয়েস কল",
        "মিসড ভিডিও কল",
        // Urdu
        "مسڈ کال",
        "مسڈ وائس کال",
        "مسڈ ویڈیو کال",
        // Indonesian
        "panggilan tak terjawab",
        "panggilan suara tak terjawab",
        "panggilan video tak terjawab",
        // Vietnamese
        "cuộc gọi nhỡ",
        "cuộc gọi thoại nhỡ",
        "cuộc gọi video nhỡ",
        // Thai
        "สายที่ไม่ได้รับ",
        "สายสนทนาที่ไม่ได้รับ",
        "สายวิดีโอที่ไม่ได้รับ",
        // Japanese
        "不在着信",
        "不在音声通話",
        "不在ビデオ通話",
        // Korean
        "부재중 전화",
        "부재중 음성 통화",
        "부재중 영상 통화",
        // Simplified Chinese
        "未接来电",
        "未接听电话",
        "未接语音通话",
        "未接视频通话",
        // Traditional Chinese
        "未接來電",
        "未接語音通話",
        "未接視訊通話",
        // Swedish
        "missat samtal",
        "missade samtal",
        "missat röstsamtal",
        "missat videosamtal",
        // Romanian
        "apel pierdut",
        "apeluri pierdute",
        "apel vocal pierdut",
        "apel video pierdut",
        // Czech
        "zmeškaný hovor",
        "zmeškané hovory",
        "zmeškaný hlasový hovor",
        "zmeškaný videohovor"
    )

    private val excludedPhrases = listOf(
        "missed message",
        "missed messages",
        "missed reminder",
        "missed reminders",
        "missed alarm",
        "missed alarms",
        "missed conversation",
        "missed conversations",
        "missed chat",
        "missed meeting",
        "missed task",
        "new voicemail",
        "voicemail",
        "mailbox"
    )

    private val activeCallPhrases = listOf(
        "incoming call",
        "incoming voice call",
        "incoming video call",
        "ongoing call",
        "ongoing voice call",
        "ongoing video call",
        "active call",
        "call in progress",
        "dialing",
        "ringing",
        "on hold",
        "conference call",
        "eingehender anruf",
        "eingehender sprachanruf",
        "eingehender videoanruf",
        "aktiver anruf",
        "llamada entrante",
        "llamada en curso",
        "appel entrant",
        "appel en cours",
        "chiamata in arrivo",
        "chiamata in corso",
        "chamada recebida",
        "chamada em andamento",
        "inkomende oproep",
        "połączenie przychodzące",
        "gelen arama",
        "входящий вызов",
        "входящий звонок",
        "вхідний виклик",
        "مكالمة واردة",
        "مكالمة جارية",
        "इनकमिंग कॉल",
        "आगमन कल",
        "चलिरहेको कल",
        "ইনকামিং কল",
        "آنے والی کال",
        "panggilan masuk",
        "cuộc gọi đến",
        "สายเรียกเข้า",
        "着信中",
        "수신 전화",
        "来电",
        "來電",
        "inkommande samtal",
        "apel primit",
        "příchozí hovor"
    )

    private val activeCallActionKeywords = listOf(
        "answer",
        "accept",
        "decline",
        "reject",
        "hang up",
        "end call",
        "mute",
        "speaker",
        "annehmen",
        "ablehnen",
        "auflegen",
        "contestar",
        "rechazar",
        "colgar",
        "répondre",
        "refuser",
        "raccrocher",
        "rispondi",
        "rifiuta",
        "atender",
        "recusar",
        "desligar",
        "beantwoorden",
        "weigeren",
        "ophangen",
        "odbierz",
        "odrzuć",
        "cevapla",
        "reddet",
        "ответить",
        "отклонить",
        "відповісти",
        "відхилити",
        "رفض",
        "إنهاء المكالمة",
        "उत्तर दें",
        "अस्वीकार करें",
        "जवाफ दिनुहोस्",
        "अस्वीकार गर्नुहोस्",
        "काट्नुहोस्",
        "উত্তর দিন",
        "جواب دیں",
        "jawab",
        "tolak",
        "trả lời",
        "từ chối",
        "รับสาย",
        "ปฏิเสธ",
        "応答",
        "拒否",
        "받기",
        "거절",
        "接听",
        "拒绝",
        "挂断",
        "接聽",
        "拒絕",
        "掛斷",
        "svara",
        "avvisa",
        "răspunde",
        "respinge",
        "přijmout",
        "odmítnout"
    )

    private val missedCallActionKeywords = listOf(
        "call back",
        "callback",
        "return call",
        "zurückrufen",
        "rückruf",
        "devolver llamada",
        "rappeler",
        "richiama",
        "retornar chamada",
        "ligar de volta",
        "terugbellen",
        "oddzwoń",
        "geri ara",
        "перезвонить",
        "передзвонити",
        "إعادة الاتصال",
        "معاودة الاتصال",
        "कॉल बैक",
        "वापस कॉल",
        "कल ब्याक",
        "फिर्ता कल",
        "কল ব্যাক",
        "واپس کال",
        "telepon balik",
        "panggilan balik",
        "gọi lại",
        "โทรกลับ",
        "折り返し",
        "다시 전화",
        "回拨",
        "回撥",
        "ring tillbaka",
        "sună înapoi",
        "zavolat zpět"
    )

    fun matchesMissedCall(combinedText: String): Boolean {
        if (combinedText.isBlank()) return false
        val lower = combinedText.lowercase()
        if (matchesExcluded(lower) || matchesActiveCall(lower)) return false
        return missedCallPhrases.any { phrase -> lower.contains(phrase) }
    }

    fun matchesExcluded(combinedText: String): Boolean {
        if (combinedText.isBlank()) return false
        val lower = combinedText.lowercase()
        return excludedPhrases.any { phrase -> lower.contains(phrase) }
    }

    fun matchesActiveCall(combinedText: String): Boolean {
        if (combinedText.isBlank()) return false
        val lower = combinedText.lowercase()
        return activeCallPhrases.any { phrase -> lower.contains(phrase) }
    }

    fun hasActiveCallAction(actionTitles: List<String>): Boolean {
        if (actionTitles.isEmpty()) return false
        return actionTitles.any { title ->
            val lower = title.lowercase()
            activeCallActionKeywords.any { kw -> lower.contains(kw) }
        }
    }

    private val explicitCountRegex = Regex(
        "(\\d{1,2})\\s+(?:missed|verpasste|entgangene|llamadas perdidas|" +
            "appels manqu\u00e9s|chiamate perse|chamadas perdidas|gemiste|" +
            "nieodebrane|cevaps\u0131z|\u043f\u0440\u043e\u043f\u0443\u0449\u0435\u043d\u043d\u044b\u0445|" +
            "\u092e\u093f\u0938\u094d\u0921|\u0aae\u0abf\u0ab8\u094d\u0921)"
    )

    /**
     * Explicit unread missed-call total carried by a group summary
     * ("2 missed calls") or Notification.number. Null when absent.
     */
    fun parseExplicitMissedCount(
        title: String?,
        text: String?,
        notificationNumber: Int
    ): Int? {
        if (notificationNumber in 2..20) return notificationNumber
        val combined = listOfNotNull(title, text).joinToString(" ").lowercase()
        if (!matchesMissedCall(combined)) return null
        val n = explicitCountRegex.find(combined)?.groupValues?.get(1)?.toIntOrNull()
        return n?.takeIf { it in 2..20 }
    }

    fun hasMissedCallAction(actionTitles: List<String>): Boolean {
        if (actionTitles.isEmpty()) return false
        return actionTitles.any { title ->
            val lower = title.lowercase()
            missedCallActionKeywords.any { kw -> lower.contains(kw) }
        }
    }
}

sealed interface ClassificationOutcome {
    data class Accepted(
        val reason: String,
        val matchedViaChannelOrStructure: Boolean
    ) : ClassificationOutcome

    data class Rejected(
        val eventType: String,
        val reason: String,
        val category: HistoryCategory = HistoryCategory.IGNORED_EVENT
    ) : ClassificationOutcome
}

class NotificationCallClassifier {

    fun classify(
        snapshot: CallNotificationSnapshot,
        trustedDialerPackage: String?,
        nowMillis: Long
    ): ClassificationOutcome = classify(
        snapshot = snapshot,
        trustedPackages = trustedDialerPackage?.takeIf { it.isNotBlank() }?.let { setOf(it) }.orEmpty(),
        nowMillis = nowMillis
    )

    fun classify(
        snapshot: CallNotificationSnapshot,
        trustedPackages: Set<String>,
        nowMillis: Long
    ): ClassificationOutcome {
        if (trustedPackages.isEmpty()) {
            return ClassificationOutcome.Rejected(
                eventType = "NO_TRUSTED_DIALER",
                reason = "No trusted dialer package is configured."
            )
        }

        // System telecom framework posts the missed-call notification on
        // AOSP/emulator (and some OEMs), not the dialer app. Only the
        // system can post as this package, so trust it whenever the user
        // selected any call source (deep-test run 52508453255).
        // Telecom = phone calls only: trust it only when a phone (non-VoIP)
        // source is selected, not for WhatsApp-only setups.
        val telecomTrusted = snapshot.packageName == TELECOM_FRAMEWORK_PACKAGE &&
            trustedPackages.any { it !in KNOWN_VOIP_PACKAGES }
        if (snapshot.packageName !in trustedPackages && !telecomTrusted) {
            return ClassificationOutcome.Rejected(
                eventType = "UNTRUSTED_PACKAGE_REJECTED",
                reason = "Notification package does not match any selected trusted call source."
            )
        }

        // Category alone never rejects: some dialers post missed calls with
        // a null/other category. A non-call category is rejected below only
        // when there is also no missed-call signal.

        if (snapshot.isOngoing && snapshot.category != CATEGORY_MISSED_CALL) {
            return ClassificationOutcome.Rejected(
                eventType = "ONGOING_CALL_REJECTED",
                reason = "Notification has FLAG_ONGOING_EVENT set."
            )
        }

        if (snapshot.isForegroundService) {
            return ClassificationOutcome.Rejected(
                eventType = "FOREGROUND_SERVICE_REJECTED",
                reason = "Notification is a foreground-service notification."
            )
        }

        // Group summary is the ONLY update some dialers post for the 2nd
        // missed call (children throttled/not reposted). Accept it when it
        // carries an explicit total ("2 missed calls"); the engine counts
        // only the increase and suppresses the matching child, so no
        // double count. Summary without a count stays rejected.
        if (snapshot.isGroupSummary &&
            MissedCallTextRules.parseExplicitMissedCount(
                snapshot.title, snapshot.text, snapshot.notificationNumber
            ) == null
        ) {
            return ClassificationOutcome.Rejected(
                eventType = "GROUP_SUMMARY_REJECTED",
                reason = "Notification is a group-summary notification."
            )
        }

        if (snapshot.hasFullScreenIntent) {
            return ClassificationOutcome.Rejected(
                eventType = "INCOMING_CALL_REJECTED",
                reason = "Notification includes a full-screen incoming-call intent."
            )
        }

        if (snapshot.callType in ACTIVE_OR_INCOMING_CALL_TYPES) {
            return ClassificationOutcome.Rejected(
                eventType = "CALL_STYLE_ACTIVE_REJECTED",
                reason = "Notification uses active/incoming CallStyle type (${snapshot.callType})."
            )
        }

        val combinedText = buildString {
            if (!snapshot.title.isNullOrBlank()) append(snapshot.title).append(' ')
            if (!snapshot.text.isNullOrBlank()) append(snapshot.text)
        }.trim()

        if (MissedCallTextRules.hasActiveCallAction(snapshot.actionTitles) ||
            MissedCallTextRules.matchesActiveCall(combinedText)
        ) {
            return ClassificationOutcome.Rejected(
                eventType = "ACTIVE_CALL_INDICATORS_REJECTED",
                reason = "Notification carries active or incoming call actions/indicators."
            )
        }

        if (MissedCallTextRules.matchesExcluded(combinedText)) {
            return ClassificationOutcome.Rejected(
                eventType = "EXCLUDED_TEXT_REJECTED",
                reason = "Notification matched an excluded non-missed-call phrase."
            )
        }

        val lowerChannel = snapshot.channelId?.lowercase().orEmpty()
        if (lowerChannel.contains("voicemail") ||
            lowerChannel.contains("incoming") ||
            lowerChannel.contains("ongoing") ||
            lowerChannel.contains("chat") ||
            lowerChannel.contains("message")
        ) {
            return ClassificationOutcome.Rejected(
                eventType = "NON_MISSED_CHANNEL_REJECTED",
                reason = "Notification channel indicates chat, voicemail, or active call rather than a missed call."
            )
        }

        if (snapshot.postTimeMillis <= 0L ||
            snapshot.postTimeMillis > nowMillis + MAX_FUTURE_SKEW_MILLIS ||
            nowMillis - snapshot.postTimeMillis > MAX_STALE_EVENT_MILLIS
        ) {
            return ClassificationOutcome.Rejected(
                eventType = "INVALID_TIMESTAMP_REJECTED",
                reason = "Notification timestamp is missing, stale, or invalid."
            )
        }

        val channelIndicatesMissed = lowerChannel.contains("missed") ||
            lowerChannel.contains("unanswered")
        val tagIndicatesMissed = snapshot.tag?.lowercase()?.contains("missed") == true
        val actionIndicatesMissed = MissedCallTextRules.hasMissedCallAction(snapshot.actionTitles)
        val textIndicatesMissed = MissedCallTextRules.matchesMissedCall(combinedText)
        val hasPositiveMissedSignal = channelIndicatesMissed ||
            tagIndicatesMissed ||
            actionIndicatesMissed ||
            textIndicatesMissed

        if (snapshot.wasPreviouslyActiveCallKey && !hasPositiveMissedSignal) {
            return ClassificationOutcome.Rejected(
                eventType = "ACTIVE_CALL_LIFECYCLE_REJECTED",
                reason = "Notification key was previously observed as an active or incoming call."
            )
        }

        return when {
            channelIndicatesMissed || tagIndicatesMissed -> ClassificationOutcome.Accepted(
                reason = "Trusted call source matched missed-call channel/tag signal.",
                matchedViaChannelOrStructure = true
            )
            actionIndicatesMissed -> ClassificationOutcome.Accepted(
                reason = "Trusted call source matched missed-call follow-up action.",
                matchedViaChannelOrStructure = true
            )
            textIndicatesMissed -> ClassificationOutcome.Accepted(
                reason = "Trusted call source matched missed-call text indicator.",
                matchedViaChannelOrStructure = false
            )
            snapshot.category != null && snapshot.category !in ALLOWED_CATEGORIES ->
                ClassificationOutcome.Rejected(
                    eventType = "NON_CALL_CATEGORY_REJECTED",
                    reason = "Notification category is not a call category (${snapshot.category}) and no missed-call signal was present."
                )
            else -> ClassificationOutcome.Rejected(
                eventType = "UNCONFIRMED_CALL_EVENT_REJECTED",
                reason = "Trusted call source notification lacked missed-call confirmation signals."
            )
        }
    }

    companion object {
        const val CATEGORY_CALL = "call"
        const val CATEGORY_MISSED_CALL = "missed_call"
        const val TELECOM_FRAMEWORK_PACKAGE = "com.android.server.telecom"
        // Mirror of AndroidDialerCandidateDetector.KNOWN_VOIP_PACKAGES.
        private val KNOWN_VOIP_PACKAGES = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "com.viber.voip",
            "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thoughtcrime.securesms", "com.facebook.orca",
            "com.skype.raider", "com.google.android.apps.meetings",
            "com.google.android.apps.tachyon", "com.imo.android.imoim",
            "jp.naver.line.android", "com.tencent.mm",
            "im.thebot.messenger", "com.discord", "com.microsoft.teams"
        )
        private val ALLOWED_CATEGORIES = setOf(CATEGORY_CALL, CATEGORY_MISSED_CALL)
        private val ACTIVE_OR_INCOMING_CALL_TYPES = setOf(1, 2, 3)
        private const val MAX_FUTURE_SKEW_MILLIS = 5 * 60_000L
        private const val MAX_STALE_EVENT_MILLIS = 24 * 60 * 60_000L
    }
}
