package com.tomer.ontheway.domain

import com.tomer.ontheway.domain.model.EmailMessage

fun testEmail(
    senderEmail: String,
    senderName: String = "",
    subject: String = "",
    bodyPlainText: String = "",
    bodyHtml: String = "",
    id: String = "msg-1",
    receivedAtEpochMillis: Long = 0L,
): EmailMessage = EmailMessage(
    id = id,
    subject = subject,
    senderEmail = senderEmail,
    senderName = senderName,
    bodyPlainText = bodyPlainText,
    bodyHtml = bodyHtml,
    receivedAtEpochMillis = receivedAtEpochMillis,
)
