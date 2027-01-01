package com.tomer.ontheway.core.ui.theme

import androidx.compose.ui.graphics.Color

// Brand palette, taken directly from design-ref/on_the_way.html's Tailwind config
// (brand.dark/slate/accent/sky/bg/border) and its slate/sky/emerald/rose/amber Tailwind shades.
val BrandDark = Color(0xFF0F172A) // slate-900
val BrandSlate = Color(0xFF1E293B) // slate-800
val BrandAccent = Color(0xFF0284C7) // sky-600
val BrandSky = Color(0xFF0EA5E9) // sky-500
val BrandBg = Color(0xFFF4F6F9)
val BrandBorder = Color(0xFFE6EBF1)

val SkyContainerLight = Color(0xFFE0F2FE) // sky-100-ish, selected nav icon background
val SlateSurfaceLight = Color(0xFFFFFFFF)
val SlateOnSurfaceLight = Color(0xFF0F172A)
val SlateOnSurfaceVariantLight = Color(0xFF64748B) // slate-500
val SlateOutlineLight = Color(0xFFE6EBF1)

val EmeraldLight = Color(0xFF10B981) // emerald-500, delivered dot/pill
val EmeraldContainerLight = Color(0xFFECFDF5) // emerald-50
val EmeraldOnContainerLight = Color(0xFF047857) // emerald-700
val ToastSuccessTextLight = Color(0xFF065F46) // emerald-800, success toast text (light mode)
val ConfirmContainerLight = Color(0xFFD8EEEB) // "Confirm pickup" button
val ConfirmOutlineLight = Color(0xFFA6E0D0)
val ConfirmOutlineDark = Color(0xFF047857)
val RoseLight = Color(0xFFF43F5E) // rose-500, suggestions badge / destructive
val RoseContainerLight = Color(0xFFFFF1F2) // rose-50
val RoseOnContainerLight = Color(0xFFE11D48) // rose-600
val AmberContainerLight = Color(0xFFFFFBEB) // amber-50
val AmberOnContainerLight = Color(0xFFD97706) // amber-600
val SlateContainerLight = Color(0xFFF1F5F9) // slate-100, "registered" chip background
val ProgressTrackLight = Color(0xFFE2E8F0) // slate-200, progress bar "not yet reached" segment - more contrast against a white card than slate-100 (near-indistinguishable from it)
val VioletLight = Color(0xFF8B5CF6) // violet-500, progress bar "current step" marker
val VioletContainerLight = Color(0xFFEDE9FE) // violet-100
val VioletOnContainerLight = Color(0xFF6D28D9) // violet-700

// Dark theme: same hue family, darkened - no 1:1 mockup reference since the mockup is light-only.
val BrandDarkSurface = Color(0xFF0B1220)
val BrandDarkSurfaceVariant = Color(0xFF151F2E)
val SlateOnSurfaceDark = Color(0xFFE2E8F0)
val SlateOnSurfaceVariantDark = Color(0xFF94A3B8)
val SlateOutlineDark = Color(0xFF293548)
val SkyContainerDark = Color(0xFF0C3A52)

val EmeraldDark = Color(0xFF34D399)
val EmeraldContainerDark = Color(0xFF064E3B)
val EmeraldOnContainerDark = Color(0xFF6EE7B7)
val RoseDark = Color(0xFFFB7185)
val RoseContainerDark = Color(0xFF4C0519)
val RoseOnContainerDark = Color(0xFFFDA4AF)
val AmberContainerDark = Color(0xFF451A03)
val AmberOnContainerDark = Color(0xFFFBBF24)
val SlateContainerDark = Color(0xFF1E293B)
val VioletDark = Color(0xFFA78BFA) // violet-400, lighter for contrast on a dark surface
val VioletContainerDark = Color(0xFF4C1D95) // violet-900
val VioletOnContainerDark = Color(0xFFC4B5FD) // violet-300

/** Status-chip colors for [com.tomer.ontheway.domain.model.NormalizedStatus] (not a MaterialTheme role). */
object StatusColors {
    val InTransit = BrandAccent
    val OutForDelivery = AmberOnContainerLight
    val Delivered = EmeraldOnContainerLight
    val Exception = RoseOnContainerLight
    val Stale = SlateOnSurfaceVariantLight
}
