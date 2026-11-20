package com.example.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

data class SupportedLanguage(
    val tag: String?,
    val nativeName: String
)

object LocaleHelper {
    private const val PREFS_NAME = "urgent_call_locale"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"

    val SUPPORTED_LANGUAGES: List<SupportedLanguage> = listOf(
        SupportedLanguage(null, ""),
        SupportedLanguage("en", "English"),
        SupportedLanguage("ar", "العربية"),
        SupportedLanguage("bn", "বাংলা"),
        SupportedLanguage("cs", "Čeština"),
        SupportedLanguage("de", "Deutsch"),
        SupportedLanguage("es", "Español"),
        SupportedLanguage("fr", "Français"),
        SupportedLanguage("hi", "हिन्दी"),
        SupportedLanguage("id", "Bahasa Indonesia"),
        SupportedLanguage("it", "Italiano"),
        SupportedLanguage("ja", "日本語"),
        SupportedLanguage("ko", "한국어"),
        SupportedLanguage("ne", "नेपाली"),
        SupportedLanguage("nl", "Nederlands"),
        SupportedLanguage("pl", "Polski"),
        SupportedLanguage("pt", "Português"),
        SupportedLanguage("ro", "Română"),
        SupportedLanguage("ru", "Русский"),
        SupportedLanguage("sv", "Svenska"),
        SupportedLanguage("th", "ไทย"),
        SupportedLanguage("tr", "Türkçe"),
        SupportedLanguage("uk", "Українська"),
        SupportedLanguage("ur", "اردو"),
        SupportedLanguage("vi", "Tiếng Việt"),
        SupportedLanguage("zh-CN", "简体中文"),
        SupportedLanguage("zh-TW", "繁體中文")
    )

    val SUPPORTED_LANGUAGE_TAGS: Set<String> = SUPPORTED_LANGUAGES
        .mapNotNull { it.tag }
        .toSet()

    fun sanitizeTag(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val normalized = normalizeTag(raw)
        return normalized.takeIf { it in SUPPORTED_LANGUAGE_TAGS }
    }

    fun normalizeTag(raw: String): String {
        val trimmed = raw.trim().replace('_', '-')
        if (trimmed.equals("in", ignoreCase = true) || trimmed.startsWith("in-", ignoreCase = true)) {
            return "id"
        }
        if (trimmed.equals("zh-Hans", ignoreCase = true) || trimmed.equals("zh-CN", ignoreCase = true) || trimmed.equals("zh-SG", ignoreCase = true)) {
            return "zh-CN"
        }
        if (trimmed.equals("zh-Hant", ignoreCase = true) || trimmed.equals("zh-TW", ignoreCase = true) || trimmed.equals("zh-HK", ignoreCase = true) || trimmed.equals("zh-MO", ignoreCase = true)) {
            return "zh-TW"
        }
        val exact = SUPPORTED_LANGUAGE_TAGS.firstOrNull { it.equals(trimmed, ignoreCase = true) }
        if (exact != null) return exact
        val primary = trimmed.substringBefore('-').lowercase(Locale.ROOT)
        return when (primary) {
            "in" -> "id"
            "zh" -> "zh-CN"
            else -> SUPPORTED_LANGUAGE_TAGS.firstOrNull { it.equals(primary, ignoreCase = true) } ?: primary
        }
    }

    fun nativeNameFor(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val sanitized = sanitizeTag(tag) ?: return null
        return SUPPORTED_LANGUAGES.firstOrNull { it.tag == sanitized }?.nativeName
    }

    fun getSavedLanguageTag(context: Context): String? {
        val systemTag = readSystemLocaleManagerTag(context)
        if (systemTag != null) {
            return systemTag
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return sanitizeTag(prefs.getString(KEY_LANGUAGE_TAG, null))
    }

    fun saveLanguageTag(context: Context, tag: String?) {
        val sanitized = sanitizeTag(tag)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (sanitized != null) {
                putString(KEY_LANGUAGE_TAG, sanitized)
            } else {
                remove(KEY_LANGUAGE_TAG)
            }
        }.commit()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val manager = context.getSystemService(LocaleManager::class.java)
                manager?.applicationLocales = if (sanitized == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(sanitized)
                }
            }
        }
    }

    fun readSystemLocaleManagerTag(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return@runCatching null
            val locales = manager.applicationLocales
            if (locales.isEmpty) null else sanitizeTag(locales[0]?.toLanguageTag())
        }.getOrNull()
    }

    fun wrapContext(base: Context): Context {
        val tag = getSavedLanguageTag(base) ?: return base
        return applyLocaleToContext(base, tag)
    }

    fun localizedContext(context: Context): Context {
        val tag = getSavedLanguageTag(context) ?: return context
        return applyLocaleToContext(context, tag)
    }

    fun applyLocaleToContext(base: Context, tag: String): Context {
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
