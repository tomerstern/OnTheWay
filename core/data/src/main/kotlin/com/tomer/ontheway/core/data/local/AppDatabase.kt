package com.tomer.ontheway.core.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.tomer.ontheway.core.data.local.dao.PackageDao
import com.tomer.ontheway.core.data.local.dao.PickupPointDao
import com.tomer.ontheway.core.data.local.dao.ScannedEmailDao
import com.tomer.ontheway.core.data.local.dao.SuggestionDao
import com.tomer.ontheway.core.data.local.dao.TrackingEventDao
import com.tomer.ontheway.core.data.local.dao.TrackingNumberDao
import com.tomer.ontheway.core.data.local.entity.PackageEntity
import com.tomer.ontheway.core.data.local.entity.PickupPointEntity
import com.tomer.ontheway.core.data.local.entity.ScannedEmailEntity
import com.tomer.ontheway.core.data.local.entity.SuggestionEntity
import com.tomer.ontheway.core.data.local.entity.TrackingEventEntity
import com.tomer.ontheway.core.data.local.entity.TrackingNumberEntity

@Database(
    entities = [
        PackageEntity::class,
        TrackingNumberEntity::class,
        TrackingEventEntity::class,
        SuggestionEntity::class,
        ScannedEmailEntity::class,
        PickupPointEntity::class,
    ],
    // v4: added PackageEntity.isRegisteredForTracking and a uniqueness index on tracking_events
    // (SPEC.md section 7 / Phase 4 tracking-provider quota conservation).
    // v5: added TrackingNumberEntity.trackerId - the provider's per-shipment tracker id, needed
    // to fetch status by trackerId instead of re-posting the tracking number every refresh.
    // v6: added TrackingEventEntity.hasTimeComponent - a date-only event (e.g. Israel Post) must
    // never be displayed with a fabricated midnight-UTC time that renders as a misleading local time.
    // v7: added TrackingNumberEntity.trackingProviderId - pins a tracking number to whichever
    // provider (Ship24 or 17TRACK, SPEC.md section 7 Phase 7) actually registered it, so a later
    // provider switch in Settings can't send its trackerId to the wrong provider's API.
    // v8: added TrackingEventEntity.source - distinguishes a provider-polled event from one
    // parsed directly out of a scanned email (SPEC.md section 7, zero-cost email coverage).
    // v9: added PackageEntity.externalTrackingUrl - a store's own tracking page for a package with
    // no real carrier tracking number (e.g. an Amazon order, SPEC.md section 5.1 follow-up).
    // v10: added PackageEntity.archivedAtEpochMillis - a dedicated "when archived" sort key for the
    // Archive screen, separate from lastUpdateAtEpochMillis (which means "last real status update"
    // and is shown on the card - archiving must never overwrite it with a fake recent update time).
    // v11: added pickup_points - where a package is waiting, from Israel Post's text messages.
    // v12: added PickupPointEntity.confirmUrl.
    // v13: added PickupPointEntity.courier - Cheetah's messages give a pickup point too.
    version = 13,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun packageDao(): PackageDao
    abstract fun trackingNumberDao(): TrackingNumberDao
    abstract fun trackingEventDao(): TrackingEventDao
    abstract fun suggestionDao(): SuggestionDao
    abstract fun scannedEmailDao(): ScannedEmailDao
    abstract fun pickupPointDao(): PickupPointDao

    companion object {
        const val DATABASE_NAME = "ontheway.db"

        // Every schema change has a real Migration here - there is no destructive-migration
        // fallback anywhere in this app (see DatabaseModule.provideAppDatabase). A missing
        // Migration must crash the app loudly rather than silently wipe real user data; a
        // real-device incident (schema downgrade from an unreleased build wiped the local DB)
        // is exactly why this discipline is non-negotiable now.

        /** No schema change between v1 and v2 (version bumped with nothing to migrate). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) = Unit
        }

        /** No schema change between v2 and v3 (version bumped with nothing to migrate). */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) = Unit
        }

        /** v4: added PackageEntity.isRegisteredForTracking and a uniqueness index on tracking_events. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE packages ADD COLUMN isRegisteredForTracking INTEGER NOT NULL DEFAULT 0")
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "`index_tracking_events_trackingNumberId_timestampEpochMillis_description` " +
                        "ON `tracking_events` (`trackingNumberId`, `timestampEpochMillis`, `description`)",
                )
            }
        }

        /** v5: added TrackingNumberEntity.trackerId. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tracking_numbers ADD COLUMN trackerId TEXT")
            }
        }

        /** v6: added TrackingEventEntity.hasTimeComponent. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tracking_events ADD COLUMN hasTimeComponent INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** v7: added TrackingNumberEntity.trackingProviderId. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tracking_numbers ADD COLUMN trackingProviderId TEXT")
            }
        }

        /** v8: added TrackingEventEntity.source. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE tracking_events ADD COLUMN source TEXT NOT NULL DEFAULT 'PROVIDER'")
            }
        }

        /** v9: added PackageEntity.externalTrackingUrl. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE packages ADD COLUMN externalTrackingUrl TEXT")
            }
        }

        /**
         * v10: added PackageEntity.archivedAtEpochMillis. Left null for every package already
         * archived at migration time - there's no reliable prior signal for exactly when an
         * already-archived package was archived, so those simply sort after every freshly-archived
         * package from now on (see PackageDao.observeArchived) rather than guessing a value.
         *
         * Also corrects, once, the specific data corruption the old (pre-v10) `archive()` query
         * caused: it overwrote `lastUpdateAtEpochMillis` - "last real status update", shown on the
         * card - with the archive timestamp, which is wrong the moment a package is later restored
         * (it's then an active package showing a fake recent update, and can jump to the top of the
         * active list it didn't earn). This repairs any package where that already happened, by
         * resetting `lastUpdateAtEpochMillis` back to its own latest real tracking-event timestamp -
         * safe and general (not keyed to a specific row): no code path ever intentionally sets this
         * field ahead of the latest recorded event (see RefreshTrackingUseCase's own kdoc), so a
         * package where the stored value is later than its latest event only got that way via the
         * bug this version fixes. A package with no tracking events at all (nothing to recompute
         * from) is left untouched. This is a one-time repair tied to this exact version jump, not a
         * recurring rule - compare `DeleteOldPackagesUseCase`/`OldPackageCleanup`.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE packages ADD COLUMN archivedAtEpochMillis INTEGER")
                connection.execSQL(
                    """
                    UPDATE packages
                    SET lastUpdateAtEpochMillis = (
                        SELECT MAX(te.timestampEpochMillis) FROM tracking_events te
                        INNER JOIN tracking_numbers tn ON tn.id = te.trackingNumberId
                        WHERE tn.packageId = packages.id
                    )
                    WHERE (
                        SELECT MAX(te.timestampEpochMillis) FROM tracking_events te
                        INNER JOIN tracking_numbers tn ON tn.id = te.trackingNumberId
                        WHERE tn.packageId = packages.id
                    ) < lastUpdateAtEpochMillis
                    """.trimIndent(),
                )
            }
        }

        /** v11: added the pickup_points table. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pickup_points` (`trackingNumberId` INTEGER NOT NULL, `userId` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `address` TEXT, `shelfCode` TEXT, `notifiedAtEpochMillis` INTEGER NOT NULL, " +
                        "`collectBy` TEXT, `latitude` REAL, `longitude` REAL, `openingHours` TEXT, " +
                        "`detailsFetchedAtEpochMillis` INTEGER, PRIMARY KEY(`trackingNumberId`), " +
                        "FOREIGN KEY(`trackingNumberId`) REFERENCES `tracking_numbers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
            }
        }

        /** v12: added PickupPointEntity.confirmUrl. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE pickup_points ADD COLUMN confirmUrl TEXT")
            }
        }

        /** v13: added PickupPointEntity.courier. Every pickup point stored before it is Israel Post's. */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE pickup_points ADD COLUMN courier TEXT NOT NULL DEFAULT 'ISRAEL_POST'")
            }
        }

        val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
        )
    }
}
