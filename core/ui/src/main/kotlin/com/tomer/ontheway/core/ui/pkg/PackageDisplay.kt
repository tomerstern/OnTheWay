package com.tomer.ontheway.core.ui.pkg

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tomer.ontheway.core.ui.theme.EmeraldContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldContainerLight
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerLight
import com.tomer.ontheway.core.ui.theme.InterFontFamily
import com.tomer.ontheway.core.ui.R
import com.tomer.ontheway.core.ui.theme.AmberContainerDark
import com.tomer.ontheway.core.ui.theme.BrandAccent
import com.tomer.ontheway.core.ui.theme.BrandSky
import com.tomer.ontheway.core.ui.theme.EmeraldContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldContainerLight
import com.tomer.ontheway.core.ui.theme.EmeraldDark
import com.tomer.ontheway.core.ui.theme.EmeraldLight
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerDark
import com.tomer.ontheway.core.ui.theme.EmeraldOnContainerLight
import com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme
import com.tomer.ontheway.core.ui.theme.OnTheWayShapes
import com.tomer.ontheway.core.ui.theme.PillShape
import com.tomer.ontheway.core.ui.theme.ProgressTrackLight
import com.tomer.ontheway.core.ui.theme.RoseContainerDark
import com.tomer.ontheway.core.ui.theme.RoseContainerLight
import com.tomer.ontheway.core.ui.theme.RoseDark
import com.tomer.ontheway.core.ui.theme.RoseLight
import com.tomer.ontheway.core.ui.theme.RoseOnContainerDark
import com.tomer.ontheway.core.ui.theme.RoseOnContainerLight
import com.tomer.ontheway.core.ui.theme.SkyContainerDark
import com.tomer.ontheway.core.ui.theme.SkyContainerLight
import com.tomer.ontheway.core.ui.theme.SlateContainerDark
import com.tomer.ontheway.core.ui.theme.SlateContainerLight
import com.tomer.ontheway.core.ui.theme.SlateOnSurfaceVariantDark
import com.tomer.ontheway.core.ui.theme.SlateOnSurfaceVariantLight
import com.tomer.ontheway.core.ui.theme.VioletContainerDark
import com.tomer.ontheway.core.ui.theme.VioletContainerLight
import com.tomer.ontheway.core.ui.theme.VioletDark
import com.tomer.ontheway.core.ui.theme.VioletLight
import com.tomer.ontheway.core.ui.theme.VioletOnContainerDark
import com.tomer.ontheway.core.ui.theme.VioletOnContainerLight
import com.tomer.ontheway.domain.model.Carrier
import com.tomer.ontheway.domain.model.KnownStores
import com.tomer.ontheway.domain.model.NormalizedStatus
import com.tomer.ontheway.domain.model.Package
import com.tomer.ontheway.domain.model.StoreDefinition
import java.io.File
import kotlin.math.abs

/**
 * Coil can't resolve a bare absolute path (no URI scheme) to a fetcher - images downloaded before
 * [com.tomer.ontheway.core.data.repository.OkHttpImageCacheRepository] started returning a proper
 * `file://` URI are stuck in storage with the old bare-path format, so this normalizes either
 * shape into something Coil's `AsyncImage` can actually load.
 */
fun productImageModel(productImageLocalPath: String?): String? {
    if (productImageLocalPath.isNullOrBlank()) return null
    // File.toURI() omits the authority slashes when there is none, producing "file:/path" (one
    // slash) rather than "file:///path" - so checking for "://" here misses that form and
    // re-wraps an already-valid URI as if it were a bare path, corrupting it. A bare legacy path
    // on Android always starts with "/", never "file:", so checking the scheme prefix is correct.
    if (productImageLocalPath.startsWith("file:")) return productImageLocalPath
    return File(productImageLocalPath).toURI().toString()
}

/** Never falls back to the sender/store name as a product name (SPEC.md section 5.4) - shows a distinct placeholder instead when nothing was extracted. */
@Composable
fun displayProductName(pkg: Package): String {
    val productName = pkg.productName
    if (!productName.isNullOrBlank()) return productName
    val storeDisplayName = KnownStores.findById(pkg.storeId)?.localizedName()
    return if (storeDisplayName != null) {
        stringResource(R.string.package_product_placeholder_with_store, storeDisplayName)
    } else {
        stringResource(R.string.package_product_placeholder_unknown)
    }
}

@Composable
fun NormalizedStatus.displayLabel(): String = stringResource(
    when (this) {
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
    },
)

/** Carrier id -> short display name, used only when a package has no recognized [Package.storeId] to show a chip for. */
@Composable
fun Carrier.displayName(): String = when (this) {
    Carrier.UPU_POST -> "UPU Post"
    Carrier.UPS -> "UPS"
    Carrier.FEDEX -> "FedEx"
    Carrier.DHL -> "DHL"
    Carrier.USPS -> "USPS"
    Carrier.AMAZON_LOGISTICS -> "Amazon Logistics"
    Carrier.CAINIAO -> "Cainiao"
    Carrier.YANWEN -> "Yanwen"
    Carrier.ISRAEL_POST -> stringResource(R.string.carrier_israel_post)
    Carrier.BAR_LTD -> stringResource(R.string.carrier_bar_ltd)
    Carrier.CHEETAH -> stringResource(R.string.carrier_cheetah)
    Carrier.HFD -> "Epost (HFD)"
    Carrier.PARCEL_HOME -> "Parcel Home"
    Carrier.AMAZON_ORDER -> "Amazon"
    Carrier.STORE_ORDER -> ""
    Carrier.UNKNOWN -> ""
}

/** [StoreDefinition.displayName] is a fixed name in the pure-Kotlin domain module; the two that are in Hebrew get translated here. */
@Composable
private fun StoreDefinition.localizedName(): String = when (id) {
    KnownStores.ISRAEL_POST.id -> stringResource(R.string.carrier_israel_post)
    KnownStores.BAR_LTD.id -> stringResource(R.string.carrier_bar_ltd)
    else -> displayName
}

/** Free-text search over what a package card shows. [query] must already be trimmed and lowercased. */
fun Package.matchesSearch(query: String): Boolean =
    query.isBlank() ||
        productName?.lowercase()?.contains(query) == true ||
        orderNumber?.lowercase()?.contains(query) == true ||
        trackingNumbers.any { !it.carrier.isOrderReference && it.value.lowercase().contains(query) }

/** The store/carrier chip text (design-ref/on_the_way.html's card chip) - the recognized store name when there is one, else the first tracking number's carrier. */
@Composable
fun Package.storeOrCarrierDisplayName(): String? {
    KnownStores.findById(storeId)?.let { return it.localizedName() }
    val carrierName = trackingNumbers.firstOrNull()?.carrier?.displayName()
    return carrierName?.takeIf { it.isNotBlank() }
}

/** Same source-name resolution as [storeOrCarrierDisplayName], for a Suggestion (no persisted tracking-number list yet to read a carrier off of). */
@Composable
fun suggestionSourceDisplayName(storeId: String?, carrier: Carrier): String? {
    KnownStores.findById(storeId)?.let { return it.localizedName() }
    return carrier.displayName().takeIf { it.isNotBlank() }
}

/**
 * Which of the mockup's 4 progress-bar steps a status represents - step 1 "נקלט" (info received),
 * step 2 "בדרך" (in transit, including arrival in the destination country/customs - still moving
 * through the pipeline, not yet at the final mile), step 3 "מחכה לאיסוף" (the final mile:
 * out-for-delivery, ready-for-pickup, or a failed delivery attempt), step 4 "נמסר" (delivered).
 * [NormalizedStatus.EXCEPTION] keeps step 2's position (it's a mid-transit problem) and
 * [NormalizedStatus.FAILED_ATTEMPT] keeps step 3's, but [ShipmentProgressBar] renders both in red
 * via [pillColors] rather than the normal active color.
 */
fun NormalizedStatus.progressStep(): Int = when (this) {
    NormalizedStatus.INFO_RECEIVED, NormalizedStatus.NOT_FOUND, NormalizedStatus.STALE -> 1
    NormalizedStatus.IN_TRANSIT,
    NormalizedStatus.EXCEPTION,
    NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY,
    NormalizedStatus.CUSTOMS,
    -> 2
    NormalizedStatus.READY_FOR_PICKUP,
    NormalizedStatus.OUT_FOR_DELIVERY,
    NormalizedStatus.FAILED_ATTEMPT,
    -> 3
    NormalizedStatus.DELIVERED -> 4
}

/** Deterministic pastel placeholder color for a store/carrier id, used when a package has no product image. */
fun placeholderColorFor(key: String?, isDark: Boolean = false): Color {
    val palette = if (isDark) {
        listOf(
            Color(0xFF3B2A5C), // purple-900-ish
            SkyContainerDark,
            EmeraldContainerDark,
            AmberContainerDark,
            RoseContainerDark,
            Color(0xFF4A2C12), // orange-900-ish
            SlateContainerDark,
        )
    } else {
        listOf(
            Color(0xFFF3E8FF), // purple-50
            Color(0xFFE0F2FE), // sky-50
            Color(0xFFECFDF5), // emerald-50
            Color(0xFFFFFBEB), // amber-50
            Color(0xFFFFF1F2), // rose-50
            Color(0xFFFFEDD5), // orange-50
            Color(0xFFF1F5F9), // slate-100
        )
    }
    if (key.isNullOrBlank()) return palette.last()
    return palette[abs(key.hashCode()) % palette.size]
}

internal data class StatusPillColors(val container: Color, val content: Color, val dot: Color)

/**
 * Pill container/content/dot colors per status, grouped by the same 4 lifecycle stages as
 * [progressStep] (plus a problem override) - [ShipmentProgressBar] reuses this same [StatusPillColors.dot]
 * value as its filled-segment color, so the bar and the pill always agree for a given status:
 * stage 1 "נקלט" (INFO_RECEIVED/STALE) -> gray, stage 2 "בדרך" (IN_TRANSIT/ARRIVED_IN_DESTINATION_COUNTRY/
 * CUSTOMS) -> blue, stage 3 "מחכה לאיסוף" (READY_FOR_PICKUP/OUT_FOR_DELIVERY) -> violet, DELIVERED ->
 * green. EXCEPTION/FAILED_ATTEMPT/NOT_FOUND are a red "problem" group independent of their
 * [progressStep] (e.g. EXCEPTION keeps step 2's segment count but is colored red, not blue).
 */
internal fun NormalizedStatus.pillColors(isDark: Boolean): StatusPillColors = when (this) {
    NormalizedStatus.DELIVERED ->
        if (isDark) StatusPillColors(EmeraldContainerDark, EmeraldOnContainerDark, EmeraldDark)
        else StatusPillColors(EmeraldContainerLight, EmeraldOnContainerLight, EmeraldLight)
    NormalizedStatus.IN_TRANSIT, NormalizedStatus.ARRIVED_IN_DESTINATION_COUNTRY, NormalizedStatus.CUSTOMS ->
        if (isDark) StatusPillColors(SkyContainerDark, Color.White, BrandSky)
        else StatusPillColors(SkyContainerLight, BrandAccent, BrandSky)
    NormalizedStatus.READY_FOR_PICKUP, NormalizedStatus.OUT_FOR_DELIVERY ->
        if (isDark) StatusPillColors(VioletContainerDark, VioletOnContainerDark, VioletDark)
        else StatusPillColors(VioletContainerLight, VioletOnContainerLight, VioletLight)
    NormalizedStatus.FAILED_ATTEMPT, NormalizedStatus.EXCEPTION, NormalizedStatus.NOT_FOUND ->
        if (isDark) StatusPillColors(RoseContainerDark, RoseOnContainerDark, RoseDark)
        else StatusPillColors(RoseContainerLight, RoseOnContainerLight, RoseLight)
    NormalizedStatus.INFO_RECEIVED, NormalizedStatus.STALE ->
        if (isDark) StatusPillColors(SlateContainerDark, SlateOnSurfaceVariantDark, SlateOnSurfaceVariantDark)
        else StatusPillColors(SlateContainerLight, SlateOnSurfaceVariantLight, SlateOnSurfaceVariantLight)
}

/** Pastel pill + colored dot (design-ref/on_the_way.html's status styling), replacing [StatusChip]'s solid-color look screen by screen as each one is redesigned. */
@Composable
fun StatusPill(status: NormalizedStatus, modifier: Modifier = Modifier) {
    val colors = status.pillColors(LocalAppDarkTheme.current)
    Surface(color = colors.container, contentColor = colors.content, shape = PillShape, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(colors.dot),
            )
            Text(text = status.displayLabel(), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** What kind of result an [OnTheWayToastHost] toast is reporting, driving its icon/tint. */
enum class ToastType { NEUTRAL, SUCCESS, ERROR }

/**
 * Custom [SnackbarVisuals] carrying a [ToastType] alongside the usual message/action - lets
 * [SnackbarHostState.showToast] pass through extra styling info that the plain
 * `showSnackbar(message: String)` overload has no room for. [OnTheWayToastHost] reads this back
 * off `data.visuals`, falling back to [ToastType.NEUTRAL] for any snackbar shown via the plain
 * string overload (used e.g. by `DetailsScreen`'s copy-confirmation/add-tracking-number toasts),
 * so existing callers don't need to change.
 */
private class OnTheWayToastVisuals(
    override val message: String,
    val type: ToastType,
    override val actionLabel: String? = null,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
    override val withDismissAction: Boolean = false,
) : SnackbarVisuals

/** Shows a styled toast via [OnTheWayToastHost], carrying [type] so it renders with the matching icon/tint. */
suspend fun SnackbarHostState.showToast(
    message: String,
    type: ToastType = ToastType.NEUTRAL,
    actionLabel: String? = null,
    duration: SnackbarDuration = SnackbarDuration.Short,
): SnackbarResult = showSnackbar(OnTheWayToastVisuals(message, type, actionLabel, duration))

/**
 * App-styled toast matching the card design system, instead of M3's default Snackbar surface
 * (which reads `colorScheme.inverseSurface` - a near-black that looked dull/out of place in light
 * mode and never matched the app's own light-blue/navy card palette). Drop-in replacement for
 * `SnackbarHost` - same `SnackbarHostState` API, only the visual presentation differs.
 */
@Composable
fun OnTheWayToastHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val isDark = com.tomer.ontheway.core.ui.theme.LocalAppDarkTheme.current
    androidx.compose.material3.SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val type = (data.visuals as? OnTheWayToastVisuals)?.type ?: ToastType.NEUTRAL
        val neutralContainer = if (isDark) com.tomer.ontheway.core.ui.theme.SlateContainerDark else SkyContainerLight
        val neutralContent = if (isDark) com.tomer.ontheway.core.ui.theme.SlateOnSurfaceDark else com.tomer.ontheway.core.ui.theme.BrandDark
        val containerColor = when (type) {
            ToastType.ERROR -> if (isDark) RoseContainerDark else RoseContainerLight
            ToastType.SUCCESS -> if (isDark) neutralContainer else com.tomer.ontheway.core.ui.theme.EmeraldContainerLight
            ToastType.NEUTRAL -> neutralContainer
        }
        val contentColor = when (type) {
            ToastType.ERROR -> if (isDark) RoseOnContainerDark else RoseOnContainerLight
            ToastType.SUCCESS -> if (isDark) neutralContent else com.tomer.ontheway.core.ui.theme.ToastSuccessTextLight
            ToastType.NEUTRAL -> neutralContent
        }
        val icon = when (type) {
            ToastType.SUCCESS -> Icons.Filled.CheckCircle
            ToastType.ERROR -> Icons.Filled.ErrorOutline
            ToastType.NEUTRAL -> null
        }
        val iconColor = when (type) {
            ToastType.SUCCESS -> if (isDark) EmeraldOnContainerDark else com.tomer.ontheway.core.ui.theme.ToastSuccessTextLight
            ToastType.ERROR -> contentColor
            ToastType.NEUTRAL -> Color.Unspecified
        }
        val actionColor = if (isDark) BrandSky else BrandAccent
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = MaterialTheme.shapes.medium,
            shadowElevation = 4.dp,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(20.dp).padding(end = 10.dp),
                    )
                }
                Text(text = data.visuals.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false))
                data.visuals.actionLabel?.let { actionLabel ->
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = actionColor,
                        modifier = Modifier
                            .padding(start = 14.dp)
                            .clickable { data.performAction() },
                    )
                }
            }
        }
    }
}

/** Tracking-number chip that copies its value on tap, with Inter font for the digits (design-ref/on_the_way.html's card chip). Shared by Packages/Suggestions/Details so copy-feedback stays consistent. */
@Composable
fun CopyableTrackingNumberChip(trackingNumber: String, onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable { onCopy(trackingNumber) }
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = trackingNumber,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = InterFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            Icons.Filled.ContentCopy,
            contentDescription = stringResource(R.string.tracking_number_copy_cd),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(12.dp),
        )
    }
}

/**
 * Plain, non-interactive tracking-number label - same look as [CopyableTrackingNumberChip] minus the
 * copy affordance. Copying a tracking number is only offered on the Details screen; list-type
 * screens (Packages, Suggestions) just display it.
 */
@Composable
fun TrackingNumberLabel(trackingNumber: String, modifier: Modifier = Modifier) {
    Text(
        text = trackingNumber,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = InterFontFamily),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/**
 * The single color shared by every "filled" segment (index 0-based `< step`, see [progressStep]) of
 * [ShipmentProgressBar] for the given [status] - always [NormalizedStatus.pillColors]'s own "dot"
 * accent, so the bar and the status pill never disagree about a status's color. Visible for testing.
 */
internal fun NormalizedStatus.progressFillColor(isDark: Boolean): Color = pillColors(isDark).dot

/** Visible for testing - the shared "not yet reached" color for an unfilled segment, in either theme. */
internal fun progressEmptyColor(isDark: Boolean): Color = if (isDark) SlateContainerDark else ProgressTrackLight

/**
 * The mockup's 4-segment progress bar for a package's shipment-lifecycle position. Every segment up
 * to and including [step] (see [progressStep]) is filled with [NormalizedStatus.progressFillColor] for
 * [status] - one color for all of them, not a per-segment gradient - and every segment after [step]
 * stays [progressEmptyColor]. [status] alone decides the filled color (gray/blue/violet/green/red);
 * [step] alone decides how many segments are filled - the two are deliberately independent, which is
 * what lets EXCEPTION/FAILED_ATTEMPT keep their normal step's segment count while still rendering red.
 */
@Composable
fun ShipmentProgressBar(step: Int, status: NormalizedStatus, modifier: Modifier = Modifier) {
    val isDark = LocalAppDarkTheme.current
    val filledColor = status.progressFillColor(isDark)
    val emptyColor = progressEmptyColor(isDark)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(4) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(OnTheWayShapes.extraSmall)
                    .background(if (index + 1 <= step) filledColor else emptyColor),
            )
        }
    }
}
