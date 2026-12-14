package com.junior0310.caramp.services.i18n

import androidx.core.os.LocaleListCompat
import com.junior0310.caramp.Core

class Translator(private val core: Core) {
    val translations = Translations(core)

    suspend fun onChange(fn: (Translation) -> Unit) {
        core.settings.language.flow.collect {
            fn(getCurrentTranslation())
        }
    }

    fun getCurrentTranslation() = core.settings.language.value
        ?.let { translations.parse(it) }
        ?: getDefaultTranslation()

    fun getDefaultTranslation(): Translation {
        val localeCode = getDefaultLocaleCode()
        return translations.parse(localeCode)
    }

    fun getLocaleDisplayName(localeCode: String) =
        translations.localeDisplayNames[localeCode]

    fun getLocaleNativeName(localeCode: String) =
        translations.localeNativeNames[localeCode]

    fun getDefaultLocaleDisplayName() = getLocaleDisplayName(getDefaultLocaleCode())!!
    fun getDefaultLocaleNativeName() = getLocaleNativeName(getDefaultLocaleCode())!!
    fun getDefaultLocaleCode() = LocaleListCompat.getDefault()[0]?.language
        ?.takeIf { translations.supports(it) }
        ?: translations.defaultLocaleCode
}
