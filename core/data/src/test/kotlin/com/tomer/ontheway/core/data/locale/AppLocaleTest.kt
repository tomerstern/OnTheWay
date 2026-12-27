package com.tomer.ontheway.core.data.locale

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import java.util.Locale

class AppLocaleTest {
    private val hebrew = Locale.forLanguageTag("he-IL")
    private val british = Locale.forLanguageTag("en-GB")
    private val french = Locale.forLanguageTag("fr-FR")

    private fun resolve(language: AppLanguage, vararg system: Locale) = AppLocale.resolveLocale(language, system.toList())

    @Test
    fun `explicit choice wins over the system language`() {
        assertThat(resolve(AppLanguage.HEBREW, british)).isEqualTo(Locale.forLanguageTag("he"))
        assertThat(resolve(AppLanguage.ENGLISH, hebrew)).isEqualTo(Locale.ENGLISH)
    }

    @Test
    fun `english keeps the system region`() {
        assertThat(resolve(AppLanguage.ENGLISH, hebrew, british)).isEqualTo(british)
    }

    @Test
    fun `system follows the first supported system language`() {
        assertThat(resolve(AppLanguage.SYSTEM, hebrew, british)).isEqualTo(Locale.forLanguageTag("he"))
        assertThat(resolve(AppLanguage.SYSTEM, british, hebrew)).isEqualTo(british)
        assertThat(resolve(AppLanguage.SYSTEM, french, hebrew)).isEqualTo(Locale.forLanguageTag("he"))
    }

    @Test
    fun `system falls back to english when nothing is supported`() {
        assertThat(resolve(AppLanguage.SYSTEM, french)).isEqualTo(Locale.ENGLISH)
        assertThat(resolve(AppLanguage.SYSTEM)).isEqualTo(Locale.ENGLISH)
    }
}
