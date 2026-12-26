package io.github.openlever.opensms.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import java.util.Locale

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ZH("zh"),
    EN("en");

    companion object {
        fun fromTag(tag: String?): AppLanguage = when (tag?.trim()?.lowercase(Locale.ROOT)) {
            "zh" -> ZH
            "en" -> EN
            else -> SYSTEM
        }
    }
}

object AppLocale {
    private const val PREFS_NAME = "opensms_locale"
    private const val KEY_LANGUAGE = "language"

    fun current(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_LANGUAGE)) {
            return AppLanguage.fromTag(prefs.getString(KEY_LANGUAGE, ""))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return readSystemLocale(context)
        }
        return AppLanguage.SYSTEM
    }

    fun wrap(base: Context): Context {
        val language = current(base)
        if (language.tag.isEmpty()) return base
        val locale = Locale.forLanguageTag(language.tag)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
        }
        return base.createConfigurationContext(config)
    }

    fun setLanguage(activity: Activity, language: AppLanguage) {
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.tag)
            .commit()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            syncSystemLocale(activity, language)
        }
        activity.recreate()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun readSystemLocale(context: Context): AppLanguage {
        val locales = runCatching {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales
        }.getOrNull() ?: return AppLanguage.SYSTEM
        if (locales.isEmpty) return AppLanguage.SYSTEM
        val lang = locales[0]?.language.orEmpty()
        return when {
            lang.equals("zh", ignoreCase = true) -> AppLanguage.ZH
            lang.equals("en", ignoreCase = true) -> AppLanguage.EN
            else -> AppLanguage.SYSTEM
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun syncSystemLocale(context: Context, language: AppLanguage) {
        runCatching {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (language == AppLanguage.SYSTEM) LocaleList.getEmptyLocaleList()
                else LocaleList.forLanguageTags(language.tag)
        }
    }
}
