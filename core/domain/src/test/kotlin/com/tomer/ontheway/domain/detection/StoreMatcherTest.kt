package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.KnownStores
import org.junit.jupiter.api.Test

class StoreMatcherTest {

    @Test
    fun `matches by sender domain`() {
        val store = StoreMatcher.match("noreply@mail.aliexpress.com", "AliExpress")
        assertThat(store).isEqualTo(KnownStores.ALIEXPRESS)
    }

    @Test
    fun `matches by sender display name when domain is generic`() {
        val store = StoreMatcher.match("updates@notifications.example.com", "Temu Order Updates")
        assertThat(store).isEqualTo(KnownStores.TEMU)
    }

    @Test
    fun `matches Hebrew sender name for Israel Post`() {
        val store = StoreMatcher.match("info@israelpost.co.il", "דואר ישראל")
        assertThat(store).isEqualTo(KnownStores.ISRAEL_POST)
    }

    @Test
    fun `unknown sender returns null`() {
        val store = StoreMatcher.match("someone@random-shop.example", "Random Shop")
        assertThat(store).isNull()
    }

    @Test
    fun `matching is case-insensitive`() {
        val store = StoreMatcher.match("NoReply@SHEIN.com", "SHEIN")
        assertThat(store).isEqualTo(KnownStores.SHEIN)
    }
}
