package com.tomer.ontheway.domain.detection

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class HtmlUtilsTest {

    @Test
    fun `strips tags without gluing adjacent words`() {
        val html = "<p>Your order <b>has shipped</b>!</p>"
        assertThat(HtmlUtils.stripTags(html)).isEqualTo("Your order has shipped !")
    }

    @Test
    fun `removes script and style blocks entirely`() {
        val html = "<style>.x{color:red}</style><p>Hello</p><script>var x=1;</script>"
        assertThat(HtmlUtils.stripTags(html)).isEqualTo("Hello")
    }

    @Test
    fun `decodes common entities`() {
        val html = "Tom&nbsp;&amp;&nbsp;Jerry &lt;tag&gt;"
        assertThat(HtmlUtils.stripTags(html)).isEqualTo("Tom & Jerry <tag>")
    }

    @Test
    fun `blank input returns empty string`() {
        assertThat(HtmlUtils.stripTags("")).isEqualTo("")
        assertThat(HtmlUtils.stripTags("   ")).isEqualTo("")
    }

    @Test
    fun `extracts multiple hrefs with single or double quotes`() {
        val html = """<a href="https://a.example/x?tracking=ABC">x</a><a href='https://b.example/y'>y</a>"""
        assertThat(HtmlUtils.extractHrefs(html)).containsExactly(
            "https://a.example/x?tracking=ABC",
            "https://b.example/y",
        )
    }

    @Test
    fun `no hrefs returns empty list`() {
        assertThat(HtmlUtils.extractHrefs("<p>no links here</p>")).isEmpty()
    }
}
