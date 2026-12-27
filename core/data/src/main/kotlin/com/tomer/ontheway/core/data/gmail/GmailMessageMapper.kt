package com.tomer.ontheway.core.data.gmail

import com.tomer.ontheway.domain.model.EmailMessage
import java.util.Base64

/**
 * Maps a Gmail API message resource to the domain [EmailMessage] shape. Gmail already decodes
 * MIME-encoded headers (unlike raw .eml), and already splits multipart bodies into a part tree -
 * this just walks that tree for the first text/plain and text/html parts and base64url-decodes them.
 */
object GmailMessageMapper {

    fun map(response: GmailMessageResponse): EmailMessage {
        val headers = response.payload?.headers.orEmpty()
        val from = headerValue(headers, "From").orEmpty()
        val subject = headerValue(headers, "Subject").orEmpty()

        val plainText = StringBuilder()
        val html = StringBuilder()
        response.payload?.let { collectBodies(it, plainText, html) }

        return EmailMessage(
            id = response.id,
            subject = subject,
            senderEmail = extractEmailAddress(from),
            senderName = extractDisplayName(from),
            bodyPlainText = plainText.toString(),
            bodyHtml = html.toString(),
            receivedAtEpochMillis = response.internalDate?.toLongOrNull() ?: 0L,
        )
    }

    /** Spam/trash are excluded at the query level for a full scan, but history.list has no query - check labels too (SPEC.md section 4). */
    fun isExcludedFromScanning(response: GmailMessageResponse): Boolean =
        "SPAM" in response.labelIds || "TRASH" in response.labelIds

    private fun collectBodies(part: GmailMessagePart, plainText: StringBuilder, html: StringBuilder) {
        val mimeType = part.mimeType?.lowercase().orEmpty()
        when {
            mimeType == "text/plain" && plainText.isEmpty() -> part.body?.data?.let { plainText.append(decodeBase64Url(it)) }
            mimeType == "text/html" && html.isEmpty() -> part.body?.data?.let { html.append(decodeBase64Url(it)) }
            else -> part.parts?.forEach { collectBodies(it, plainText, html) }
        }
    }

    private fun decodeBase64Url(data: String): String = try {
        String(Base64.getUrlDecoder().decode(data), Charsets.UTF_8)
    } catch (e: IllegalArgumentException) {
        ""
    }

    private fun headerValue(headers: List<GmailHeader>, name: String): String? =
        headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value

    private val emailInAngleBrackets = Regex("<([^>]+)>")

    private fun extractEmailAddress(from: String): String =
        emailInAngleBrackets.find(from)?.groupValues?.get(1) ?: from.trim()

    private fun extractDisplayName(from: String): String =
        from.replace(emailInAngleBrackets, "").trim().trim('"')
}
