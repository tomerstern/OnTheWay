package com.tomer.ontheway.domain.sms

import com.google.common.truth.Truth.assertThat
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import org.junit.jupiter.api.Test

class ShipmentSmsParserTest {
    private fun parse(body: String, sender: String = "Israel_Post") = ShipmentSmsParser.parse(SmsMessage(sender, body, 1L))

    @Test
    fun `a waiting message gives the place, address and shelf code`() {
        val match = parse(WAITING)!!

        assertThat(match.status).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(match.newPackageNumber).isEqualTo("RS1740283956Y")
        assertThat(match.pickup).isEqualTo(ShipmentSmsParser.Pickup("הפינה של דנה בע\"מ", "הרצל 5 חולון", "ג 1234", "https://sop1.biz/t/b/"))
        assertThat(match.description).doesNotContain("ישראל ישראלי")
        assertThat(match.description).doesNotContain("http")
    }

    @Test
    fun `Cheetah's waiting message gives the shop, address, shelf and link, without the name`() {
        val match = parse(CHEETAH_WAITING, "CHEETAH")!!

        assertThat(match.status).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(match.newPackageNumber).isEqualTo("CN26111400012345")
        assertThat(match.candidateNumbers).containsExactly("CN26111400012345")
        assertThat(match.pickup).isEqualTo(
            ShipmentSmsParser.Pickup("צ'יטה שופס ח\"ן ק.שרת", "דנה כהן 3 חולון", "3031", "https://u.cheetahint.com/abc123", Carrier.CHEETAH),
        )
        assertThat(match.description).isEqualTo("משלוח CN26111400012345 (חבילה 104000001) ממתין במדף 3031 בנקודת המסירה צ'יטה שופס ח\"ן ק.שרת,דנה כהן 3 חולון")
    }

    @Test
    fun `Cheetah's older wording with the hours inside keeps them out of the address`() {
        val match = parse(
            "שלום ישראל ישראלי, איזה כיף :), משלוח מספר AE039000001 (חבילה 94000001) ממתין לאיסוף במדף 4094 בנקודת המסירה צ'יטה שופס ח\"ן ק.שרת,*דנה כהן* 3 חולון," +
                "פרטים:חנות בשרות עצמי.ימים א'-ה' 12:00-19:00. להגעה https://maps.app.goo.gl/abc. לפרטים ואישור איסוף לחץ כאן https://u.cheetahint.com/abc123 מומלץ",
            "CHEETAH",
        )!!

        assertThat(match.newPackageNumber).isEqualTo("AE039000001")
        assertThat(match.pickup!!.address).isEqualTo("דנה כהן 3 חולון")
        assertThat(match.pickup!!.confirmUrl).isEqualTo("https://u.cheetahint.com/abc123")
    }

    @Test
    fun `Cheetah's reminder is still waiting, at the same place`() {
        val match = parse(
            "שלום ישראל ישראלי, ב 20/10 בשעה 09:26 ביצענו ספירה בחנות  צ'יטה שופס ח\"ן ק.שרת,*דנה כהן* 3 חולון והמשלוח AE041000001 (חבילה 103000001) " +
                "עדיין מחכה לך במדף 6049 .לשעות פתיחה ,פרטים ואישור איסוף לחץ כאן https://u.cheetahint.com/abc123 מומלץ לאסוף תוך 2 ימי עסקים",
            "CHEETAH",
        )!!

        assertThat(match.status).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(match.newPackageNumber).isEqualTo("AE041000001")
        assertThat(match.pickup!!.name).isEqualTo("צ'יטה שופס ח\"ן ק.שרת")
        assertThat(match.pickup!!.address).isEqualTo("דנה כהן 3 חולון")
        assertThat(match.pickup!!.shelfCode).isEqualTo("6049")
    }

    @Test
    fun `Cheetah's message about a parcel still abroad is in transit, its other messages are ignored`() {
        val abroad = parse("שלום ישראל ישראלי משלוח CN26111400012345 בדרכו לישראל, לאחר שחרורו מהמכס המשלוח ישלח לנקודת האיסוף", "CHEETAH")!!
        assertThat(abroad.status).isEqualTo(NormalizedStatus.IN_TRANSIT)
        assertThat(abroad.pickup).isNull()
        assertThat(abroad.description).isEqualTo("משלוח CN26111400012345 בדרכו לישראל")

        assertThat(parse("היי ישראל ישראלי, נא לאשר/לשנות נקודת מסירה ולבצע פעולות נוספות למשלוח AE041000001 בקישור https://u.cheetahint.com/a", "CHEETAH")).isNull()
        assertThat(parse("שלום ישראל ישראלי משלוח שמספרו ZYIL0000000101594 הוקם במערכת *וטרם הגיע לישראל*", "CHEETAH")).isNull()
    }

    @Test
    fun `a link that isn't Cheetah's is dropped, and another sender can't pose with the same words`() {
        assertThat(parse(CHEETAH_WAITING.replace("u.cheetahint.com", "cheetahint.com.example.com"), "CHEETAH")!!.pickup!!.confirmUrl).isNull()
        val other = parse(CHEETAH_WAITING, "+972500000000")!!
        assertThat(other.newPackageNumber).isNull()
        assertThat(other.pickup).isNull()
    }

    @Test
    fun `a post office without a kind in brackets is kept whole`() {
        val pickup = parse("משלוח RS1740283956Y\nממתין בסניף הדואר הראשי, הרצל 5 חולון.\n\nתודה")!!.pickup!!

        assertThat(pickup.name).isEqualTo("סניף הדואר הראשי, הרצל 5 חולון")
        assertThat(pickup.address).isNull()
        assertThat(pickup.shelfCode).isNull()
    }

    @Test
    fun `a message about a parcel still abroad is in transit, although it mentions customs and pickup`() {
        val match = parse(
            "שלום ישראל ישראלי,\nמשלוח RS1740283956Y מחו\"ל בדרכו לארץ. לאחר שחרורו ממכס, הוא ישלח לנקודת האיסוף המשויכת לכתובת.\n" +
                "ניתן לבחור נקודת מסירה שונה באמצעות הקישור: https://example.com/t/a/ .",
        )!!

        assertThat(match.status).isEqualTo(NormalizedStatus.IN_TRANSIT)
        assertThat(match.pickup).isNull()
        assertThat(match.description).isEqualTo("משלוח RS1740283956Y מחו\"ל בדרכו לארץ")
    }

    @Test
    fun `an arrived message is recognized`() {
        val match = parse("שלום ישראל ישראלי,\nמשלוח מספר RS1740283956Y מחו\"ל הגיע לארץ ובדרכו אליך.\nלמעקב אחר המשלוח לחץ כאן  https://example.com/t/a/")!!

        assertThat(match.status).isEqualTo(NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY)
    }

    @Test
    fun `messages with no number or no shipment news are ignored`() {
        assertThat(parse("קוד האימות שלך הוא 123456", "MyBank")).isNull()
        assertThat(parse("חשבונית 123456789012 מוכנה", "Shop")).isNull()
        assertThat(parse("נדבר מחר?", "+972500000000")).isNull()
    }

    @Test
    fun `an id inside a link is not a tracking number`() {
        assertThat(parse("החבילה ממתינה בחנות. https://example.com/RS1740283956Y")).isNull()
    }

    @Test
    fun `a collection link to an unfamiliar address is dropped`() {
        assertThat(parse(WAITING.replace("sop1.biz", "sop1.biz.example.com"))!!.pickup!!.confirmUrl).isNull()
        assertThat(parse(WAITING.replace("https://sop1.biz", "http://sop1.biz"))!!.pickup!!.confirmUrl).isNull()
    }

    @Test
    fun `another sender never yields a pickup point`() {
        val match = parse(WAITING, sender = "SomeCourier")!!

        assertThat(match.courier).isNull()
        assertThat(match.pickup).isNull()
    }

    @Test
    fun `an Epost pickup message gives the place, the code and the store`() {
        val match = parse(EPOST_WAITING, "0529997777")!!

        assertThat(match.status).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(match.candidateNumbers).containsExactly("AP00100200000001", "004800001", "99400001").inOrder()
        assertThat(match.newPackageNumber).isEqualTo("99400001")
        assertThat(match.storeId).isEqualTo("aliexpress")
        assertThat(match.pickup).isEqualTo(ShipmentSmsParser.Pickup("לוקר meex חולון", null, "531000", "http://hfd.sh/AbC123", Carrier.HFD))
        // The same words from anyone else open nothing.
        assertThat(parse(EPOST_WAITING, "+972500000000")?.newPackageNumber).isNull()
        assertThat(parse(EPOST_WAITING.replace("hfd.sh", "hfd.sh.example.com"), "0529997777")!!.pickup!!.confirmUrl).isNull()
    }

    @Test
    fun `an Epost pickup message with the address inside gives the address`() {
        val match = parse(
            "שלום ישראל ישראלי, משלוח EPOST ממתין לאיסופך מעמדה: לוקר meex חולון קוד לקבלת החבילה: 736000 בכתובת הרצל 1 חולון " +
                "פרטים:ראשון-שבת 24/7 בחניון. חבילה שלא תיאסף עד מחר מהלוקר תוחזר לספק. מספר המשלוח הוא  AP00835300000001 93600001",
            "+972529997777",
        )!!

        assertThat(match.newPackageNumber).isEqualTo("93600001")
        assertThat(match.pickup).isEqualTo(ShipmentSmsParser.Pickup("לוקר meex חולון", "הרצל 1 חולון", "736000", null, Carrier.HFD))
    }

    @Test
    fun `HFD's other messages follow the package without keeping the address`() {
        fun check(body: String, status: NormalizedStatus, opens: String?) {
            val match = parse(body, "0529997777")!!
            assertThat(match.status).isEqualTo(status)
            assertThat(match.newPackageNumber).isEqualTo(opens)
            assertThat(match.candidateNumbers).contains("99400001")
            assertThat(match.description).doesNotContain("הרצל")
        }
        check("שלום ישראל ישראלי, משלוח שהזמנת מחו'ל שמספרו 99400001 נמצא בדרכו לישראל. וסמוכה לכתובת: הרצל 4 חולון. http://hfd.sh/a1", NormalizedStatus.IN_TRANSIT, "99400001")
        check("שלום ישראל ישראלי ההזמנה שלך מעלי אקספרס שמספרה 99400001 הועברה לחברת המשלוחים HFD ותצא להפצה בקרוב .", NormalizedStatus.IN_TRANSIT, "99400001")
        check("שלום, משלוח שמספרו AP00100200000001 99400001 מחברת עלי אקספרס ינותב לנקודת החלוקה  הקרובה", NormalizedStatus.IN_TRANSIT, "99400001")
        check("שלום, חבילה מספר  99400001  מ- shop תסופק במהלך היום לכתובת הרצל 4 חולון", NormalizedStatus.OUT_FOR_DELIVERY, "99400001")
        check("היי, משלוח 99400001 מshop נמסר הרגע לישראל . בברכה HFD שליחויות", NormalizedStatus.DELIVERED, null)
        assertThat(parse("היי, קוד האימות שלך הוא 2139.", "HFD")).isNull()
    }

    @Test
    fun `a Parcel Home message gives the code, the place and the opening hours`() {
        val match = parse(PARCEL_HOME, "ParcelHome")!!

        assertThat(match.status).isEqualTo(NormalizedStatus.READY_FOR_PICKUP)
        assertThat(match.newPackageNumber).isEqualTo("PH8004200044")
        assertThat(match.description).isEqualTo("משלוח PH8004200044 ממתין לאיסוף ב-Parcel Home, לאסוף תוך 2 ימי עסקים")
        val pickup = match.pickup!!
        assertThat(pickup.name).isEqualTo("Parcel Home, סופרטל")
        assertThat(pickup.address).isEqualTo("הרצל 5 חולון")
        assertThat(pickup.shelfCode).isEqualTo("5-2-7000-14")
        assertThat(pickup.confirmUrl).isNull()
        assertThat(pickup.hours!!.encode()).isEqualTo("1=840-1140;2=660-1140;3=660-1140;4=660-1140;5=660-1140;6=540-780")
        assertThat(parse(PARCEL_HOME, "SomeoneElse")?.newPackageNumber).isNull()
    }

    @Test
    fun `Parcel Home's reminder with the address before the code is read too`() {
        val match = parse(
            "שלום,ישראל ישראלי\nבתאריך 01/05/2026, יש לך חבילה ממתינה לאיסוף שהגיעה Parcel Home, \nכתובת: הרצל 4 חולון מתחם סיטי\n" +
                "החבילה שלא נאספה תוך 14 ימים מהגעתה לחנות,ייחזר למחסן לוגיסטי\nקוד איסוף:8-3-4000-40\n\nמשלוח מספר:PH8002700026\nאין להשיב להודעה זו.",
            "ParcelHome",
        )!!

        assertThat(match.newPackageNumber).isEqualTo("PH8002700026")
        assertThat(match.pickup).isEqualTo(ShipmentSmsParser.Pickup("Parcel Home", "הרצל 4 חולון מתחם סיטי", "8-3-4000-40", null, Carrier.PARCEL_HOME, null))
    }

    companion object {
        const val PARCEL_HOME = "שלום, ישראל ישראלי\nבתאריך 24/11/2026, יש לך חבילה הגיעה ל-Parcel Home, נא לאסוף את החבילה תוך 2 ימי עסקים.\nקוד איסוף:5-2-7000-14\n\n" +
            "1.מספר ארונית:5\n2.מספר מדף:2\n3.מספר חבילה:7000\n4.קוד אימות:14\n\nכתובת: הרצל 5 חולון *(סופרטל)*\n" +
            "שעות פתיחה:ראשון 14:00-19:00 שני-חמישי 11:00-19:00 שישי 09:00-13:00 המקום סגור במהלך החגים\nמשלוח מספר:PH8004200044\n" +
            "לחץ כאן להוראות איסוף או צור איתנו קשר:\nhttps://u.cainiao.com/AbC123\nתודה על התמיכה,Parcel Home\nאין להשיב להודעה זו."

        /** Same structure as the real message, with invented details. */
        const val EPOST_WAITING = "שלום ישראל ישראלי, משלוח Epost מספר   AP00100200000001 004800001 99400001 מחברת עלי אקספרס ממתין לאיסופך מנקודת החלוקה " +
            "עמדה: לוקר meex חולון . קוד לקבלת החבילה: 531000 לקבלת פרטי הנקודה ושעות הפעילות : http://hfd.sh/AbC123 .  יש לשים לב להגיע בשעות הפעילות. תודה, Epost"
        const val EPOST_SURVEY = "היי ישראל ישראלי, לאחרונה קיבלת משלוח בנקודת חלוקה עמדה: לוקר meex חולון . ניתן לענות על הסקר בקישור http://hfd.sh/AbC123 . חברת Epost"

        /** Same structure as the real message, with invented details. */
        const val CHEETAH_WAITING = "שלום ישראל ישראלי, איזה כיף :), משלוח CN26111400012345 (חבילה 104000001) ממתין  במדף 3031 בנקודת המסירה  " +
            "צ'יטה שופס ח\"ן ק.שרת,*דנה כהן* 3 חולון. לשעות פתיחה ,פרטים ואישור איסוף לחץ  https://u.cheetahint.com/abc123 מומלץ לאסוף תוך 3 ימי עסקים *אין להשיב להודעה זו*"

        const val WAITING = "שלום ישראל ישראלי,\nמשלוח RS1740283956Y\nג 1234\nשנשלח מחו\"ל ממתין בהפינה של דנה  בע\"מ (בית עסק) הרצל 5 חולון.\n\n" +
            "למידע נוסף:  https://example.com/t/a/ \n לתשומת לבך , ליחידות הדואר נדרש לזמן תור מראש\nלאחר קבלת המשלוח יש ללחוץ:  https://sop1.biz/t/b/ \n\nתודה, דואר ישראל"
    }
}
