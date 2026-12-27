package com.tomer.ontheway.domain.privacy

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class PiiMaskerTest {

    @Test
    fun `masks Israeli ID number after a ת,ז label`() {
        val masked = PiiMasker.mask("עש: ישראל ישראלי מספר ת.ז : 111222339 נא להציג")
        assertThat(masked).doesNotContain("111222339")
        assertThat(masked).contains("ת.ז")
    }

    @Test
    fun `masks Israeli ID number with gershayim quote label`() {
        val masked = PiiMasker.mask("ת\"ז 111222339")
        assertThat(masked).doesNotContain("111222339")
    }

    @Test
    fun `masks Israeli ID number before an ID label`() {
        val masked = PiiMasker.mask("ID: 111222339")
        assertThat(masked).doesNotContain("111222339")
    }

    @Test
    fun `does not mask a bare order number that is not phone-shaped or id-labeled`() {
        // 912345678 starts with neither '0' nor '972', so it doesn't match any Israeli phone shape either.
        val masked = PiiMasker.mask("tracking RR123456789IL order number 912345678 arrived")
        assertThat(masked).contains("912345678")
    }

    @Test
    fun `masks Israeli mobile phone number`() {
        val masked = PiiMasker.mask("צרו קשר בטלפון 050-1234567 בהקדם")
        assertThat(masked).doesNotContain("1234567")
    }

    @Test
    fun `masks Israeli landline with international prefix`() {
        val masked = PiiMasker.mask("call +972-3-1234567 for info")
        assertThat(masked).doesNotContain("1234567")
    }

    @Test
    fun `masks email address`() {
        val masked = PiiMasker.mask("contact us at support@example.com for help")
        assertThat(masked).doesNotContain("support@example.com")
    }

    @Test
    fun `masks Hebrew street address`() {
        val masked = PiiMasker.mask("המשלוח יגיע לרחוב הרצל 15 בתל אביב")
        assertThat(masked).doesNotContain("הרצל 15")
    }

    @Test
    fun `masks English street address`() {
        val masked = PiiMasker.mask("deliver to 221 Baker Street tomorrow")
        assertThat(masked).doesNotContain("221 Baker Street")
    }

    @Test
    fun `leaves ordinary tracking snippet untouched`() {
        val text = "Your package RR123456789IL has shipped via Israel Post"
        assertThat(PiiMasker.mask(text)).isEqualTo(text)
    }
}
