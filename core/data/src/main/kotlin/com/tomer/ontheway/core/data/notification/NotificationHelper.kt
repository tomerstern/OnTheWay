package com.tomer.ontheway.core.data.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tomer.ontheway.core.data.R
import com.tomer.ontheway.core.data.datastore.UserPreferences
import com.tomer.ontheway.core.data.locale.AppLocale
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.repository.SuggestionRepository
import com.tomer.ontheway.domain.usecase.PackageStatusChange
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** One Notification Channel per type, each with its own on/off toggle (SPEC.md section 8). */
@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val suggestionRepository: SuggestionRepository,
) {
    private val manager = NotificationManagerCompat.from(context)

    /** Re-wrapped on every use: the injected application context keeps the language it had at process start. */
    private val localizedContext: Context
        get() = AppLocale.wrap(context)

    fun createChannels() {
        val systemManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channels = listOf(
            NotificationType.NEW_PACKAGE to (R.string.channel_new_package_name to R.string.channel_new_package_desc),
            NotificationType.NEW_SUGGESTION to (R.string.channel_new_suggestion_name to R.string.channel_new_suggestion_desc),
            NotificationType.IN_TRANSIT to (R.string.channel_in_transit_name to R.string.channel_in_transit_desc),
            NotificationType.ARRIVED_OR_CUSTOMS to (R.string.channel_arrived_or_customs_name to R.string.channel_arrived_or_customs_desc),
            NotificationType.OUT_FOR_DELIVERY to (R.string.channel_out_for_delivery_name to R.string.channel_out_for_delivery_desc),
            NotificationType.READY_FOR_PICKUP to (R.string.channel_ready_for_pickup_name to R.string.channel_ready_for_pickup_desc),
            NotificationType.DELIVERED to (R.string.channel_delivered_name to R.string.channel_delivered_desc),
            NotificationType.PROBLEM to (R.string.channel_problem_name to R.string.channel_problem_desc),
        )
        channels.forEach { (type, names) ->
            val (nameRes, descRes) = names
            systemManager.createNotificationChannel(
                NotificationChannel(type.channelId, localizedContext.getString(nameRes), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = localizedContext.getString(descRes)
                },
            )
        }
    }

    suspend fun notifyNewPackages(count: Int) {
        if (count <= 0 || !userPreferences.isNotificationTypeEnabled(NotificationType.NEW_PACKAGE).first()) return
        notify(
            type = NotificationType.NEW_PACKAGE,
            notificationId = NEW_PACKAGES_NOTIFICATION_ID,
            title = localizedContext.getString(R.string.notification_new_packages_title),
            body = localizedContext.getString(R.string.notification_new_packages_body, count),
            // Always forces navigation to the packages list on tap, even if the app is already
            // open on some other screen - without this, tapping while backgrounded elsewhere did
            // nothing, since FLAG_ACTIVITY_CLEAR_TOP redelivers via onNewIntent with no target.
            deepLink = NotificationDeepLink.OpenPackagesScreen,
        )
    }

    /**
     * [singleSuggestionId] is set only when exactly one suggestion was created this scan - that
     * case gets a targeted notification (deep-links straight to it, plus Add/Reject actions so it
     * can be decided without opening the app at all). Multiple suggestions still get one aggregate
     * notification as before, but tapping it now also forces navigation to the Suggestions screen
     * instead of doing nothing when the app is already open elsewhere.
     */
    suspend fun notifyNewSuggestions(count: Int, singleSuggestionId: Long?) {
        if (count <= 0 || !userPreferences.isNotificationTypeEnabled(NotificationType.NEW_SUGGESTION).first()) return

        if (singleSuggestionId != null) {
            val suggestion = suggestionRepository.getById(singleSuggestionId)
            notify(
                type = NotificationType.NEW_SUGGESTION,
                notificationId = NEW_SUGGESTIONS_NOTIFICATION_ID,
                title = localizedContext.getString(R.string.notification_new_suggestion_single_title),
                body = when {
                    suggestion == null -> localizedContext.getString(R.string.notification_new_suggestions_body, 1)
                    suggestion.carrier == Carrier.STORE_ORDER ->
                        // First line of an order suggestion's snippet is the sender's name.
                        localizedContext.getString(R.string.notification_new_order_suggestion_body, suggestion.snippet.substringBefore('\n'))
                    else -> localizedContext.getString(R.string.notification_new_suggestion_single_body, suggestion.trackingNumberValue)
                },
                deepLink = NotificationDeepLink.OpenSuggestion(singleSuggestionId),
                actions = listOf(
                    NotificationAction(
                        label = localizedContext.getString(R.string.notification_action_approve),
                        intent = suggestionActionIntent(SuggestionActionFromNotificationReceiver.ACTION_APPROVE, singleSuggestionId),
                    ),
                    NotificationAction(
                        label = localizedContext.getString(R.string.notification_action_reject),
                        intent = suggestionActionIntent(SuggestionActionFromNotificationReceiver.ACTION_REJECT, singleSuggestionId),
                    ),
                ),
            )
        } else {
            notify(
                type = NotificationType.NEW_SUGGESTION,
                notificationId = NEW_SUGGESTIONS_NOTIFICATION_ID,
                title = localizedContext.getString(R.string.notification_new_suggestions_title),
                body = localizedContext.getString(R.string.notification_new_suggestions_body, count),
                deepLink = NotificationDeepLink.OpenSuggestionsScreen,
            )
        }
    }

    suspend fun notifyStatusChange(change: PackageStatusChange) {
        val type = change.newStatus.toNotificationType() ?: return
        if (!userPreferences.isNotificationTypeEnabled(type).first()) return

        val productLabel = change.productName?.takeIf { it.isNotBlank() } ?: localizedContext.getString(R.string.notification_unknown_product)
        val statusLabel = localizedContext.getString(change.newStatus.toDisplayStringRes())
        val notificationId = PACKAGE_STATUS_NOTIFICATION_ID_BASE + change.packageId.toInt()
        notify(
            type = type,
            notificationId = notificationId,
            title = localizedContext.getString(R.string.notification_status_update_title, statusLabel),
            body = localizedContext.getString(R.string.notification_status_update_body_with_product, productLabel, change.pickupPlace ?: statusLabel),
            deepLink = NotificationDeepLink.OpenPackage(change.packageId),
            actions = if (type == NotificationType.DELIVERED) {
                listOf(
                    NotificationAction(
                        label = localizedContext.getString(R.string.notification_action_archive),
                        intent = PendingIntent.getBroadcast(
                            context,
                            notificationId,
                            Intent(context, ArchiveFromNotificationReceiver::class.java).apply {
                                putExtra(NotificationDeepLink.EXTRA_OPEN_PACKAGE_ID, change.packageId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    ),
                )
            } else {
                emptyList()
            },
        )
    }

    private fun suggestionActionIntent(action: String, suggestionId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        // Distinct request codes per (action, id) so FLAG_UPDATE_CURRENT doesn't collapse the
        // Approve and Reject PendingIntents for the same suggestion into one.
        action.hashCode() xor suggestionId.toInt(),
        Intent(context, SuggestionActionFromNotificationReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationDeepLink.EXTRA_OPEN_SUGGESTION_ID, suggestionId)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // Lint's MissingPermission check doesn't follow the checkSelfPermission early-return below
    // when manager.notify() is called through the NotificationManagerCompat.from(context) field
    // rather than a freshly-created local instance - the runtime check is real, this is a known
    // lint data-flow limitation, not a missing check.
    @SuppressLint("MissingPermission")
    private fun notify(
        type: NotificationType,
        notificationId: Int,
        title: String,
        body: String,
        deepLink: NotificationDeepLink,
        actions: List<NotificationAction> = emptyList(),
    ) {
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent().apply {
                setClassName(context.packageName, MAIN_ACTIVITY_CLASS_NAME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                deepLink.applyTo(this)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, type.channelId)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)

        actions.forEach { builder.addAction(0, it.label, it.intent) }

        // POST_NOTIFICATIONS is a runtime permission on API 33+ (requested during onboarding) -
        // the user can deny or revoke it, so this must degrade silently rather than crash.
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        manager.notify(notificationId, builder.build())
    }

    private data class NotificationAction(val label: String, val intent: PendingIntent)

    private fun NormalizedStatus.toNotificationType(): NotificationType? = when (this) {
        NormalizedStatus.IN_TRANSIT -> NotificationType.IN_TRANSIT
        NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY, NormalizedStatus.CUSTOMS -> NotificationType.ARRIVED_OR_CUSTOMS
        NormalizedStatus.OUT_FOR_DELIVERY -> NotificationType.OUT_FOR_DELIVERY
        NormalizedStatus.READY_FOR_PICKUP -> NotificationType.READY_FOR_PICKUP
        NormalizedStatus.DELIVERED -> NotificationType.DELIVERED
        NormalizedStatus.FAILED_ATTEMPT, NormalizedStatus.EXCEPTION -> NotificationType.PROBLEM
        NormalizedStatus.INFO_RECEIVED, NormalizedStatus.NOT_FOUND, NormalizedStatus.STALE -> null
    }

    private fun NormalizedStatus.toDisplayStringRes(): Int = when (this) {
        NormalizedStatus.INFO_RECEIVED -> R.string.status_info_received
        NormalizedStatus.IN_TRANSIT -> R.string.status_in_transit
        NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY -> R.string.status_arrived_in_destination_country
        NormalizedStatus.CUSTOMS -> R.string.status_customs
        NormalizedStatus.OUT_FOR_DELIVERY -> R.string.status_out_for_delivery
        NormalizedStatus.READY_FOR_PICKUP -> R.string.status_ready_for_pickup
        NormalizedStatus.DELIVERED -> R.string.status_delivered
        NormalizedStatus.FAILED_ATTEMPT -> R.string.status_failed_attempt
        NormalizedStatus.EXCEPTION -> R.string.status_exception
        NormalizedStatus.NOT_FOUND -> R.string.status_not_found
        NormalizedStatus.STALE -> R.string.status_stale
    }

    companion object {
        /** :core:data can't depend on :app, so MainActivity is addressed by its runtime class name rather than a compile-time reference. */
        const val MAIN_ACTIVITY_CLASS_NAME = "com.tomer.ontheway.MainActivity"
        private const val NEW_PACKAGES_NOTIFICATION_ID = 1
        /** Not private - [SuggestionActionFromNotificationReceiver] cancels this same notification after handling an action. */
        const val NEW_SUGGESTIONS_NOTIFICATION_ID = 2
        const val PACKAGE_STATUS_NOTIFICATION_ID_BASE = 1000
    }
}
