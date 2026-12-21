package com.balalev.updroid.ui

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList

enum class AppLanguage(val tag: String, val nativeLabel: String) {
    SYSTEM("", "System"),
    ENGLISH("en", "English"),
    HUNGARIAN("hu", "Magyar"),
    GERMAN("de", "Deutsch"),
    PORTUGUESE("pt", "Português");

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            val normalized = tag?.lowercase()?.substringBefore('-')?.trim().orEmpty()
            return entries.firstOrNull { it.tag == normalized } ?: SYSTEM
        }
    }
}

object AppLanguageHelper {
    fun getCurrentLanguage(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return AppLanguage.SYSTEM
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return AppLanguage.SYSTEM
        val locales = localeManager.applicationLocales
        if (locales.isEmpty) return AppLanguage.SYSTEM
        return AppLanguage.fromTag(locales[0]?.toLanguageTag())
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
        localeManager.applicationLocales = if (language == AppLanguage.SYSTEM) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
    }
}

enum class LaunchShortcutTarget {
    CHECK_UPDATES,
    SEARCH
}

object ShortcutIntentResolver {
    const val ACTION_CHECK_UPDATES = "com.balalev.updroid.ACTION_CHECK_UPDATES"
    const val ACTION_SEARCH = "com.balalev.updroid.ACTION_SEARCH"

    fun resolve(action: String?): LaunchShortcutTarget? = when (action) {
        ACTION_CHECK_UPDATES -> LaunchShortcutTarget.CHECK_UPDATES
        ACTION_SEARCH -> LaunchShortcutTarget.SEARCH
        else -> null
    }
}
