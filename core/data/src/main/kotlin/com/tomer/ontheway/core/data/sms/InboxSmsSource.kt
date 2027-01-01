package com.tomer.ontheway.core.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.tomer.ontheway.domain.sms.SmsMessage
import com.tomer.ontheway.domain.sms.SmsSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Reads the phone's SMS inbox. Messages are only looked at in memory - never stored whole, logged or sent anywhere. */
class InboxSmsSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : SmsSource {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    override suspend fun receivedSince(sinceEpochMillis: Long): List<SmsMessage> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val columns = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val messages = mutableListOf<SmsMessage>()
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            columns,
            "${Telephony.Sms.DATE} > ?",
            arrayOf(sinceEpochMillis.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                messages += SmsMessage(cursor.getString(0).orEmpty(), cursor.getString(1).orEmpty(), cursor.getLong(2))
            }
        }
        messages
    }
}
