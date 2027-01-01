package com.tomer.ontheway.domain.sms

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.OpeningHours
import com.tomer.ontheway.domain.model.OpeningHours.Range
import org.junit.jupiter.api.Test

class IsraelPostPageParserTest {
    private fun row(day: String, vararg times: String) =
        "<div class=\"row r-time\"> <div class=\"col-lg-2 day\">$day</div> " + times.joinToString("") { "<div class=\"col-lg-5 time\">$it</div>" } + "</div>"

    private val page = "<div id=\"barcod\">RS1740283956Y</div><div class=\"prop desc \"> יש לאסוף את דבר הדואר עד לתאריך 08/01/2027</div>" +
        "<div class=\"service\" data-link=\"http://waze.to/?ll=32.010000000,34.780000000\"></div>" +
        "<div id=\"desctopActiveHours\" class=\"hours\">" +
        row("יום א'", "18:00-08:00", "") + row("יום ב'", "12:30-08:00", "18:00-15:30") + row("יום ו'", "13:00-07:00", "") +
        row("שבת", "<img src='x'> סגור", "") + "</div>"

    @Test
    fun `reads the last day, location and weekly hours`() {
        val details = IsraelPostPageParser.parse(page, "RS1740283956Y")!!

        assertThat(details.collectBy).isEqualTo("2027-01-08")
        assertThat(details.latitude).isEqualTo(32.01)
        assertThat(details.longitude).isEqualTo(34.78)
        assertThat(details.hours!!.rangesByDay).containsExactly(
            1, listOf(Range(480, 1080)),
            2, listOf(Range(480, 750), Range(930, 1080)),
            6, listOf(Range(420, 780)),
            7, emptyList<Range>(),
        )
    }

    @Test
    fun `a page about another parcel or a blocked page gives nothing`() {
        assertThat(IsraelPostPageParser.parse(page, "RS0174820356Y")).isNull()
        assertThat(IsraelPostPageParser.parse("<h1>הגישה לאתר נחסמה</h1> RS1740283956Y", "RS1740283956Y")).isNull()
    }

    @Test
    fun `hours survive being stored`() {
        val hours = IsraelPostPageParser.parse(page, "RS1740283956Y")!!.hours!!

        assertThat(OpeningHours.decode(hours.encode())).isEqualTo(hours)
    }

    @Test
    fun `open and closed states`() {
        val hours = OpeningHours(mapOf(1 to listOf(Range(480, 1080)), 6 to listOf(Range(420, 780)), 7 to emptyList()))

        assertThat(hours.stateAt(1, 600)).isEqualTo(OpeningHours.State.Open(1080))
        assertThat(hours.stateAt(1, 400)).isEqualTo(OpeningHours.State.Closed(1, 480, 0))
        assertThat(hours.stateAt(6, 780)).isEqualTo(OpeningHours.State.Closed(1, 480, 2))
        assertThat(OpeningHours(mapOf(7 to emptyList())).stateAt(7, 0)).isNull()
    }
}
