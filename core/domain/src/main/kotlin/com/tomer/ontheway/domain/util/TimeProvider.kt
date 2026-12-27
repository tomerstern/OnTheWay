package com.tomer.ontheway.domain.util

/** Avoids a direct java.lang.System dependency in :core:domain (kept KMP-portable). */
interface TimeProvider {
    fun nowEpochMillis(): Long
}
