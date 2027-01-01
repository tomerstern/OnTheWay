package com.tomer.ontheway.feature.details

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tomer.ontheway.core.data.sms.IsraelPostPageLoader
import com.tomer.ontheway.core.ui.pkg.displayProductName
import com.tomer.ontheway.core.ui.pkg.storeOrCarrierDisplayName
import com.tomer.ontheway.core.ui.theme.ConfirmContainerLight
import com.tomer.ontheway.core.ui.theme.ConfirmOutlineDark
import com.tomer.ontheway.core.ui.theme.ConfirmOutlineLight
import com.tomer.ontheway.core.ui.theme.EmeraldContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerLight
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.core.ui.theme.VioletContainerDark
import com.tomer.ontheway.core.ui.theme.VioletContainerLight
import com.tomer.ontheway.core.ui.theme.VioletOnContainerDark
import com.tomer.ontheway.core.ui.theme.VioletOnContainerLight
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.OpeningHours
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.PickupPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class PickupDetailsLoad { IDLE, LOADING, FAILED }

private class SharedPicture(val productImage: ImageBitmap?)

private val israelZone = ZoneId.of("Asia/Jerusalem")
private const val URGENT_DAYS = 2L
private const val MINUTE_MILLIS = 60_000L

/** Where the package waits: place, shelf code, last day, opening hours, and a way to get there (SPEC.md section 4.1). */
@Composable
internal fun PickupPointCard(pkg: Package, point: PickupPoint, load: PickupDetailsLoad, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = currentLocale()
    val productName = displayProductName(pkg)
    val storeName = pkg.storeOrCarrierDisplayName()
    val scope = rememberCoroutineScope()
    var askConfirm by remember { mutableStateOf(false) }
    // Set while the picture for sharing is being drawn.
    var sharedPicture by remember { mutableStateOf<SharedPicture?>(null) }
    val now = currentIsraelTime()
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlaceRow(point)
            point.shelfCode?.let { ShelfCodeRow(it, point.courier) }
            point.details?.collectBy?.let { CollectByRow(it, now.toLocalDate()) }
            val hours = point.details?.hours
            when {
                hours != null -> OpeningHoursSection(hours, now, point.courier)
                load == PickupDetailsLoad.LOADING -> InfoRow(Icons.Filled.Schedule, stringResource(R.string.details_pickup_hours_loading))
                load == PickupDetailsLoad.FAILED -> InfoRow(Icons.Filled.Schedule, stringResource(R.string.details_pickup_hours_failed))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { open(context, navigationUri(point)) }, shape = PillShape, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(text = stringResource(R.string.details_pickup_navigate), modifier = Modifier.padding(start = 6.dp))
                }
                point.confirmUrl?.let { url ->
                    ConfirmButton(stringResource(confirmLabel(point)), confirmIcon(point.courier), Modifier.weight(1f)) {
                        // Only Israel Post's link reports the package as collected. The others lead to a page with the details.
                        if (point.courier == Carrier.ISRAEL_POST) askConfirm = true else open(context, Uri.parse(url))
                    }
                }
            }
            SecondaryActions(
                onShare = {
                    if (sharedPicture == null) scope.launch { sharedPicture = SharedPicture(loadProductImage(pkg.productImageLocalPath)) }
                },
                // The other couriers have no page that can be reached from the number alone, only the message's own link above.
                onOpenWebsite = if (point.courier == Carrier.ISRAEL_POST) {
                    { open(context, Uri.parse(IsraelPostPageLoader.pageUrl(point.trackingNumberValue))) }
                } else {
                    null
                },
            )
        }
    }
    sharedPicture?.let { picture ->
        RenderToBitmap(
            onRendered = { bitmap ->
                val image = bitmap?.let { saveForSharing(context, pkg.id, it) }
                // Without the picture, the text has to carry all the details by itself.
                val text = if (image != null) shareCaption(resources, point) else pickupMessage(resources, locale, productName, storeName, pkg.orderNumber, point)
                share(context, text, image)
                sharedPicture = null
            },
        ) {
            PickupShareImage(pkg, point, picture.productImage)
        }
    }
    // Asked first, because pressing the link may already report the package as collected.
    point.confirmUrl?.takeIf { askConfirm }?.let { url ->
        AlertDialog(
            onDismissRequest = { askConfirm = false },
            title = { Text(text = stringResource(R.string.details_pickup_confirm_title)) },
            text = { Text(text = stringResource(R.string.details_pickup_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    askConfirm = false
                    open(context, Uri.parse(url))
                }) { Text(text = stringResource(R.string.details_pickup_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { askConfirm = false }) { Text(text = stringResource(R.string.details_delete_cancel)) }
            },
        )
    }
}

@Composable
internal fun PlaceRow(point: PickupPoint) {
    val (accentContainer, accent) = pickupAccent()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = accentContainer, contentColor = accent, shape = MaterialTheme.shapes.small) {
            Icon(Icons.Filled.Storefront, contentDescription = null, modifier = Modifier.padding(9.dp).size(20.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = stringResource(R.string.details_pickup_header),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = point.name, style = MaterialTheme.typography.titleSmall)
            point.address?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun ShelfCodeRow(code: String, courier: Carrier) {
    val (accentContainer, accent) = pickupAccent()
    val label = when (courier) {
        // Cheetah's shops are self-service: the number is a shelf to look for, not a code to tell the clerk.
        Carrier.CHEETAH -> R.string.details_pickup_cheetah_shelf
        Carrier.HFD -> R.string.details_pickup_hfd_code
        Carrier.PARCEL_HOME -> R.string.details_pickup_parcel_home_code
        else -> R.string.details_pickup_shelf
    }
    Surface(color = accentContainer, contentColor = accent, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        val parts = parcelHomeCodeParts(LocalResources.current, code, courier)
        if (parts != null) {
            Text(text = boldNumbers(parts), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
            return@Surface
        }
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(label), style = MaterialTheme.typography.bodySmall)
            Text(text = leftToRight(code), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

/** Parcel Home's code says where the package is: "5-2-7000-14" is locker 5, shelf 2, package 7000, verification code 14. */
private fun parcelHomeCodeParts(resources: Resources, code: String, courier: Carrier): String? {
    val parts = code.split('-').takeIf { courier == Carrier.PARCEL_HOME && it.size == 4 } ?: return null
    return resources.getString(R.string.details_pickup_parcel_home_parts, parts[0], parts[1], parts[2], parts[3])
}

private val numberRegex = Regex("\\d+")

private fun boldNumbers(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    numberRegex.findAll(text).forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.range.first, it.range.last + 1) }
}

/** Container and content colour, the same violet as the "ready for pickup" status. */
@Composable
private fun pickupAccent(): Pair<Color, Color> =
    if (LocalAppDarkTheme.current) VioletContainerDark to VioletOnContainerDark else VioletContainerLight to VioletOnContainerLight

/** Cheetah's and HFD's links open a page with the opening hours, which aren't shown anywhere else. */
private fun confirmLabel(point: PickupPoint): Int = when (point.courier) {
    Carrier.CHEETAH -> R.string.details_pickup_cheetah_link
    Carrier.HFD -> R.string.details_pickup_hfd_link
    else -> R.string.details_pickup_confirm
}

private fun confirmIcon(courier: Carrier): ImageVector = when (courier) {
    Carrier.HFD -> Icons.Filled.Schedule
    else -> Icons.Filled.CheckCircle
}

private fun shareLinkText(courier: Carrier): Int = when (courier) {
    Carrier.CHEETAH -> R.string.details_share_cheetah_link
    Carrier.HFD -> R.string.details_share_hfd_link
    else -> R.string.details_share_confirm
}

private fun shareCodeText(courier: Carrier): Int = when (courier) {
    Carrier.CHEETAH -> R.string.details_share_cheetah_shelf
    Carrier.HFD -> R.string.details_share_hfd_code
    Carrier.PARCEL_HOME -> R.string.details_share_parcel_home_code
    else -> R.string.details_share_code
}

@Composable
private fun ConfirmButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val isDark = LocalAppDarkTheme.current
    OutlinedButton(
        onClick = onClick,
        shape = PillShape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isDark) EmeraldContainerDark else ConfirmContainerLight,
            contentColor = if (isDark) EmeraldOnContainerDark else EmeraldOnContainerLight,
        ),
        border = BorderStroke(1.dp, if (isDark) ConfirmOutlineDark else ConfirmOutlineLight),
        modifier = modifier,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(text = label, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Two quieter actions drawn as one long button with a line between them, a little lower than the main buttons above. */
@Composable
private fun SecondaryActions(onShare: () -> Unit, onOpenWebsite: (() -> Unit)?) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = PillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SecondaryAction(Icons.Filled.Share, stringResource(R.string.details_pickup_share), Modifier.weight(1f), onShare)
            if (onOpenWebsite != null) {
                VerticalDivider(modifier = Modifier.height(18.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SecondaryAction(Icons.Filled.OpenInNew, stringResource(R.string.details_pickup_website), Modifier.weight(1f), onOpenWebsite)
            }
        }
    }
}

@Composable
private fun SecondaryAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * The time in Israel, moving on every minute while the card is on screen and again when the user
 * comes back to the app, so "open now" and "closed" never go stale in front of them.
 */
@Composable
private fun currentIsraelTime(): ZonedDateTime {
    val lifecycleOwner = LocalLifecycleOwner.current
    val now by produceState(ZonedDateTime.now(israelZone), lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = ZonedDateTime.now(israelZone)
                delay(MINUTE_MILLIS - System.currentTimeMillis() % MINUTE_MILLIS)
            }
        }
    }
    return now
}

@Composable
private fun CollectByRow(collectBy: String, today: LocalDate) {
    val date = remember(collectBy) { runCatching { LocalDate.parse(collectBy) }.getOrNull() } ?: return
    val daysLeft = ChronoUnit.DAYS.between(today, date)
    val dateText = date.format(collectByFormat(currentLocale()))
    val text = when {
        daysLeft < 0 -> stringResource(R.string.details_pickup_collect_by_passed, dateText)
        daysLeft == 0L -> stringResource(R.string.details_pickup_collect_by_today)
        else -> pluralStringResource(R.plurals.details_pickup_collect_by, daysLeft.toInt(), dateText, daysLeft.toInt())
    }
    InfoRow(Icons.Filled.Event, text, if (daysLeft <= URGENT_DAYS) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun OpeningHoursSection(hours: OpeningHours, now: ZonedDateTime, courier: Carrier) {
    var expanded by remember { mutableStateOf(false) }
    val state = hours.stateAt(now.dayOfWeek.toIsraeliDay(), now.hour * 60 + now.minute)
    val text = when (state) {
        is OpeningHours.State.Open -> stringResource(R.string.details_pickup_open_until, time(state.closesAt))
        is OpeningHours.State.Closed -> when (state.daysAhead) {
            0 -> stringResource(R.string.details_pickup_opens_today, time(state.opensAt))
            1 -> stringResource(R.string.details_pickup_opens_tomorrow, time(state.opensAt))
            else -> stringResource(R.string.details_pickup_opens_on, dayName(state.nextDay, currentLocale()), time(state.opensAt))
        }
        null -> stringResource(R.string.details_pickup_hours_header)
    }
    val color = when {
        state !is OpeningHours.State.Open -> MaterialTheme.colorScheme.onSurface
        LocalAppDarkTheme.current -> EmeraldOnContainerDark
        else -> EmeraldOnContainerLight
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InfoRow(Icons.Filled.Schedule, text, color, Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.details_pickup_hours_header),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            HoursTable(hours, courier)
        }
    }
}

@Composable
internal fun HoursTable(hours: OpeningHours, courier: Carrier) {
    Column(modifier = Modifier.padding(start = 26.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        hours.lines(LocalResources.current, currentLocale()).forEach { (days, times) ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = days, style = MaterialTheme.typography.bodySmall)
                Text(text = times, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            text = stringResource(if (courier == Carrier.PARCEL_HOME) R.string.details_pickup_parcel_home_hours_note else R.string.details_pickup_hours_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun InfoRow(icon: ImageVector, text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Neighbouring days with the same hours become one line. */
private fun OpeningHours.groupedDays(): List<Pair<IntRange, List<OpeningHours.Range>>> {
    val groups = mutableListOf<Pair<IntRange, List<OpeningHours.Range>>>()
    rangesByDay.entries.sortedBy { it.key }.forEach { (day, ranges) ->
        val last = groups.lastOrNull()
        if (last != null && last.first.last == day - 1 && last.second == ranges) {
            groups[groups.lastIndex] = (last.first.first..day) to ranges
        } else {
            groups += (day..day) to ranges
        }
    }
    return groups
}

private fun DayOfWeek.toIsraeliDay(): Int = value % 7 + 1

private fun dayName(israeliDay: Int, locale: Locale): String =
    DayOfWeek.of(if (israeliDay == 1) 7 else israeliDay - 1).getDisplayName(TextStyle.FULL, locale)

/** The week as (days, times) lines, for the card and for the shared message. */
private fun OpeningHours.lines(resources: Resources, locale: Locale): List<Pair<String, String>> = groupedDays().map { (days, ranges) ->
    val first = dayName(days.first, locale)
    val label = if (days.first == days.last) first else resources.getString(R.string.details_pickup_day_range, first, dayName(days.last, locale))
    val times = if (ranges.isEmpty()) {
        resources.getString(R.string.details_pickup_closed)
    } else {
        ranges.joinToString(", ") { leftToRight("${time(it.opensAt)}–${time(it.closesAt)}") }
    }
    label to times
}

/** The day alone, without how many are left. */
@Composable
internal fun collectByText(point: PickupPoint): String? = collectByText(point, currentLocale())

private fun collectByText(point: PickupPoint, locale: Locale): String? =
    point.details?.collectBy?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.format(collectByFormat(locale))

/** Goes under the picture, which already shows everything else: only what has to be pressed. */
private fun shareCaption(resources: Resources, point: PickupPoint): String =
    (navigationLines(resources, point) + confirmLines(resources, point)).joinToString("\n")

private fun navigationLines(resources: Resources, point: PickupPoint): List<String> =
    listOf(resources.getString(R.string.details_share_navigate, bold(resources.getString(R.string.details_pickup_navigate))), navigationLink(point))

private fun confirmLines(resources: Resources, point: PickupPoint): List<String> =
    point.confirmUrl?.let { listOf(resources.getString(shareLinkText(point.courier), bold(resources.getString(confirmLabel(point)))), it) }.orEmpty()

/** Everything someone else needs in order to collect the package. Lines with nothing to say are left out. */
private fun pickupMessage(resources: Resources, locale: Locale, productName: String, storeName: String?, orderNumber: String?, point: PickupPoint): String {
    val collectBy = collectByText(point, locale)
    val sections = listOf(
        listOf(resources.getString(R.string.details_share_title)),
        listOfNotNull(
            bold(productName),
            storeName?.let { resources.getString(R.string.details_share_store, it) },
            orderNumber?.let { resources.getString(R.string.details_order_number, it) },
            resources.getString(R.string.details_share_tracking_number, point.trackingNumberValue),
        ),
        listOfNotNull(
            resources.getString(R.string.details_share_place, bold(point.name)),
            point.address?.let { resources.getString(R.string.details_share_address, bold(it)) },
        ),
        listOfNotNull(
            point.shelfCode?.let { code ->
                parcelHomeCodeParts(resources, code, point.courier)?.replace(numberRegex) { bold(it.value) } ?: resources.getString(shareCodeText(point.courier), bold(code))
            },
        ),
        navigationLines(resources, point),
        listOfNotNull(collectBy?.let { resources.getString(R.string.details_share_collect_by, it) }) + point.details?.hours?.let { hours ->
            listOf(resources.getString(R.string.details_share_hours, bold(resources.getString(R.string.details_pickup_hours_header)))) + hours.lines(resources, locale).map { (days, times) -> "$days: $times" }
        }.orEmpty(),
        confirmLines(resources, point),
    )
    return sections.filter { it.isNotEmpty() }.joinToString("\n\n") { it.joinToString("\n") }
}

/** WhatsApp's bold. It only works on one line, with the stars right against the text and none inside it. */
private fun bold(text: String): String = "*" + text.replace("*", "").replace(Regex("\\s+"), " ").trim() + "*"

/** A Waze web link: opens the app where it is installed, and Waze's site otherwise. */
private fun navigationLink(point: PickupPoint): String {
    val latitude = point.details?.latitude
    val longitude = point.details?.longitude
    val target = if (latitude != null && longitude != null) {
        "ll=" + Uri.encode("$latitude,$longitude")
    } else {
        "q=" + Uri.encode(point.address ?: point.name)
    }
    return "https://waze.com/ul?$target&navigate=yes"
}

private fun collectByFormat(locale: Locale): DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)

/** With a picture, chat apps show [message] as its caption. */
private fun share(context: Context, message: String, image: Uri?) {
    val send = Intent(Intent.ACTION_SEND).setType(if (image != null) "image/jpeg" else "text/plain").putExtra(Intent.EXTRA_TEXT, message)
    if (image != null) {
        send.putExtra(Intent.EXTRA_STREAM, image).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, image)
    }
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

private fun time(minuteOfDay: Int): String = String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

/** Keeps "08:00–18:00" in that order inside a Hebrew line. */
private fun leftToRight(text: String) = "\u2066$text\u2069"

private fun navigationUri(point: PickupPoint): Uri {
    val latitude = point.details?.latitude
    val longitude = point.details?.longitude
    return if (latitude != null && longitude != null) {
        Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(point.name)})")
    } else {
        Uri.parse("geo:0,0?q=${Uri.encode(point.address ?: point.name)}")
    }
}

private fun open(context: Context, uri: Uri) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (e: ActivityNotFoundException) {
        Log.w("PickupPointCard", "No app can open a ${uri.scheme} link")
    }
}
