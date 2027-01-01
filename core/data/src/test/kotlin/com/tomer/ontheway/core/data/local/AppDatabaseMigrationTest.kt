package com.tomer.ontheway.core.data.local

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.file.Files
import kotlin.io.path.absolutePathString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Every schema version this app has ever shipped must have a real Migration, exercised here against
 * the exact CREATE TABLE statements this project's own exported schemas (core/data/schemas) recorded
 * for that version - this project has no destructive-migration fallback (see AppDatabase/
 * DatabaseModule), so a wrong or missing migration must be caught here, not discovered as data loss
 * on a real device.
 *
 * Room's own androidx.room.testing.MigrationTestHelper requires android.app.Instrumentation in this
 * Room version (2.8.5) even on its "driver" constructor, so it can't run as a plain JVM test here -
 * this drives BundledSQLiteDriver directly instead, which needs no Android framework at all.
 */
class AppDatabaseMigrationTest {

    private lateinit var dbPath: String
    private val driver = BundledSQLiteDriver()

    @BeforeEach
    fun setUp() {
        dbPath = Files.createTempDirectory("ontheway-migration-test").resolve("test.db").absolutePathString()
    }

    @AfterEach
    fun tearDown() {
        listOf("", "-wal", "-shm", "-journal").forEach { suffix -> File(dbPath + suffix).delete() }
    }

    private fun open(): SQLiteConnection = driver.open(dbPath)

    private fun columns(connection: SQLiteConnection, table: String): Map<String, ColumnInfo> {
        val result = mutableMapOf<String, ColumnInfo>()
        connection.prepare("PRAGMA table_info($table)").use { stmt ->
            while (stmt.step()) {
                val name = stmt.getText(1)
                val type = stmt.getText(2)
                val notNull = stmt.getLong(3) != 0L
                result[name] = ColumnInfo(type, notNull)
            }
        }
        return result
    }

    private data class ColumnInfo(val type: String, val notNull: Boolean)

    // --- v1 (== v2 == v3) schema, taken verbatim from core/data/schemas/.../1.json ---
    private val createPackagesV1 = "CREATE TABLE IF NOT EXISTS `packages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`userId` TEXT NOT NULL, `productName` TEXT, `storeId` TEXT, `orderNumber` TEXT, `productImageLocalPath` TEXT, " +
        "`normalizedStatus` TEXT NOT NULL, `isArchived` INTEGER NOT NULL DEFAULT 0, `isStale` INTEGER NOT NULL DEFAULT 0, " +
        "`createdAtEpochMillis` INTEGER NOT NULL, `lastUpdateAtEpochMillis` INTEGER NOT NULL, `lastUpdateDescription` TEXT, " +
        "`sourceEmailMessageId` TEXT)"
    private val createTrackingNumbersV1 = "CREATE TABLE IF NOT EXISTS `tracking_numbers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`userId` TEXT NOT NULL, `packageId` INTEGER NOT NULL, `value` TEXT NOT NULL, `carrier` TEXT NOT NULL, " +
        "`addedAtEpochMillis` INTEGER NOT NULL, FOREIGN KEY(`packageId`) REFERENCES `packages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
    private val createTrackingEventsV1 = "CREATE TABLE IF NOT EXISTS `tracking_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`userId` TEXT NOT NULL, `trackingNumberId` INTEGER NOT NULL, `timestampEpochMillis` INTEGER NOT NULL, `location` TEXT, " +
        "`description` TEXT NOT NULL, `normalizedStatus` TEXT NOT NULL, FOREIGN KEY(`trackingNumberId`) REFERENCES " +
        "`tracking_numbers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

    private fun SQLiteConnection.createV1Schema() {
        execSQL(createPackagesV1)
        execSQL(createTrackingNumbersV1)
        execSQL(createTrackingEventsV1)
        execSQL("CREATE INDEX IF NOT EXISTS `index_tracking_numbers_packageId` ON `tracking_numbers` (`packageId`)")
        execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tracking_numbers_value` ON `tracking_numbers` (`value`)")
        execSQL("CREATE INDEX IF NOT EXISTS `index_tracking_events_trackingNumberId` ON `tracking_events` (`trackingNumberId`)")
    }

    @Test
    fun `migration 1 to 2 and 2 to 3 are no-ops`() {
        open().use { connection ->
            connection.createV1Schema()
            AppDatabase.MIGRATION_1_2.migrate(connection)
            AppDatabase.MIGRATION_2_3.migrate(connection)
            // Must not throw, and the schema must be unchanged.
            assertThat(columns(connection, "packages").keys).doesNotContain("isRegisteredForTracking")
        }
    }

    @Test
    fun `migration 3 to 4 adds isRegisteredForTracking and preserves existing rows`() {
        open().use { connection ->
            connection.createV1Schema()
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 'Surviving Product', 'INFO_RECEIVED', 0, 0, 1000, 1000)",
            )

            AppDatabase.MIGRATION_3_4.migrate(connection)

            val cols = columns(connection, "packages")
            assertThat(cols["isRegisteredForTracking"]).isEqualTo(ColumnInfo("INTEGER", true))
            connection.prepare("SELECT productName, isRegisteredForTracking FROM packages WHERE id = 1").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0)).isEqualTo("Surviving Product")
                assertThat(stmt.getLong(1)).isEqualTo(0L)
            }
        }
    }

    @Test
    fun `migration 4 to 5 adds nullable trackerId`() {
        open().use { connection ->
            connection.createV1Schema()
            AppDatabase.MIGRATION_3_4.migrate(connection)
            AppDatabase.MIGRATION_4_5.migrate(connection)

            val cols = columns(connection, "tracking_numbers")
            assertThat(cols["trackerId"]).isEqualTo(ColumnInfo("TEXT", false))
        }
    }

    @Test
    fun `migration 5 to 6 adds hasTimeComponent defaulting true`() {
        open().use { connection ->
            connection.createV1Schema()
            AppDatabase.MIGRATION_3_4.migrate(connection)
            AppDatabase.MIGRATION_4_5.migrate(connection)
            connection.execSQL(
                "INSERT INTO tracking_numbers (id, userId, packageId, value, carrier, addedAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 1, 'RS123456789Y', 'ISRAEL_POST', 1000)",
            )
            connection.execSQL(
                "INSERT INTO tracking_events (id, userId, trackingNumberId, timestampEpochMillis, description, normalizedStatus) " +
                    "VALUES (1, 'user@example.com', 1, 1000, 'In transit', 'IN_TRANSIT')",
            )

            AppDatabase.MIGRATION_5_6.migrate(connection)

            val cols = columns(connection, "tracking_events")
            assertThat(cols["hasTimeComponent"]).isEqualTo(ColumnInfo("INTEGER", true))
            connection.prepare("SELECT hasTimeComponent FROM tracking_events WHERE id = 1").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getLong(0)).isEqualTo(1L)
            }
        }
    }

    @Test
    fun `migration 6 to 7 adds nullable trackingProviderId`() {
        open().use { connection ->
            connection.createV1Schema()
            AppDatabase.MIGRATION_3_4.migrate(connection)
            AppDatabase.MIGRATION_4_5.migrate(connection)
            AppDatabase.MIGRATION_5_6.migrate(connection)
            AppDatabase.MIGRATION_6_7.migrate(connection)

            val cols = columns(connection, "tracking_numbers")
            assertThat(cols["trackingProviderId"]).isEqualTo(ColumnInfo("TEXT", false))
        }
    }

    @Test
    fun `migration 9 to 10 adds nullable archivedAtEpochMillis and preserves existing rows`() {
        open().use { connection ->
            connection.createV1Schema()
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 'Surviving Product', 'DELIVERED', 1, 0, 1000, 2000)",
            )
            AppDatabase.MIGRATION_3_4.migrate(connection)
            AppDatabase.MIGRATION_4_5.migrate(connection)
            AppDatabase.MIGRATION_5_6.migrate(connection)
            AppDatabase.MIGRATION_6_7.migrate(connection)
            AppDatabase.MIGRATION_7_8.migrate(connection)
            AppDatabase.MIGRATION_8_9.migrate(connection)

            AppDatabase.MIGRATION_9_10.migrate(connection)

            val cols = columns(connection, "packages")
            assertThat(cols["archivedAtEpochMillis"]).isEqualTo(ColumnInfo("INTEGER", false))
            // A package already archived before this migration has no retroactive signal for when -
            // it must come through as null (not 0, not lastUpdateAtEpochMillis), exactly as documented.
            connection.prepare("SELECT productName, lastUpdateAtEpochMillis, archivedAtEpochMillis FROM packages WHERE id = 1").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0)).isEqualTo("Surviving Product")
                assertThat(stmt.getLong(1)).isEqualTo(2000L)
                assertThat(stmt.isNull(2)).isTrue()
            }
        }
    }

    @Test
    fun `migration 9 to 10 corrects lastUpdateAtEpochMillis wrongly bumped by the old archive query`() {
        open().use { connection ->
            connection.createV1Schema()
            // Package 1: the bug scenario - archived-then-restored under the old archive() query,
            // which overwrote lastUpdateAtEpochMillis with the archive timestamp (9999) even though
            // its latest real tracking event (the delivery) happened earlier (5000).
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 'Bugged Product', 'DELIVERED', 0, 0, 1000, 9999)",
            )
            connection.execSQL(
                "INSERT INTO tracking_numbers (id, userId, packageId, value, carrier, addedAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 1, 'RS123456789Y', 'ISRAEL_POST', 1000)",
            )
            connection.execSQL(
                "INSERT INTO tracking_events (id, userId, trackingNumberId, timestampEpochMillis, description, normalizedStatus) " +
                    "VALUES (1, 'user@example.com', 1, 5000, 'Delivered', 'DELIVERED')",
            )
            // Package 2: never bugged - lastUpdateAtEpochMillis already matches its latest event, must be left alone.
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(2, 'user@example.com', 'Healthy Product', 'IN_TRANSIT', 0, 0, 1000, 5000)",
            )
            connection.execSQL(
                "INSERT INTO tracking_numbers (id, userId, packageId, value, carrier, addedAtEpochMillis) VALUES " +
                    "(2, 'user@example.com', 2, 'RS223456789Y', 'ISRAEL_POST', 1000)",
            )
            connection.execSQL(
                "INSERT INTO tracking_events (id, userId, trackingNumberId, timestampEpochMillis, description, normalizedStatus) " +
                    "VALUES (2, 'user@example.com', 2, 5000, 'In transit', 'IN_TRANSIT')",
            )
            // Package 3: never had any tracking event at all - nothing to recompute from, must be left alone.
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(3, 'user@example.com', 'No Events Product', 'INFO_RECEIVED', 0, 0, 1000, 1000)",
            )
            AppDatabase.MIGRATION_3_4.migrate(connection)
            AppDatabase.MIGRATION_4_5.migrate(connection)
            AppDatabase.MIGRATION_5_6.migrate(connection)
            AppDatabase.MIGRATION_6_7.migrate(connection)
            AppDatabase.MIGRATION_7_8.migrate(connection)
            AppDatabase.MIGRATION_8_9.migrate(connection)

            AppDatabase.MIGRATION_9_10.migrate(connection)

            fun lastUpdate(id: Int): Long {
                connection.prepare("SELECT lastUpdateAtEpochMillis FROM packages WHERE id = $id").use { stmt ->
                    assertThat(stmt.step()).isTrue()
                    return stmt.getLong(0)
                }
            }
            assertThat(lastUpdate(1)).isEqualTo(5000L)
            assertThat(lastUpdate(2)).isEqualTo(5000L)
            assertThat(lastUpdate(3)).isEqualTo(1000L)
        }
    }

    @Test
    fun `migration 10 to 11 creates exactly the table Room expects`() {
        open().use { connection ->
            connection.createV1Schema()
            // Later versions only add columns, which SQLite writes into the stored statement differently.
            AppDatabase.ALL_MIGRATIONS.filter { it.endVersion <= 11 }.forEach { it.migrate(connection) }

            val schema = java.io.File("schemas/com.tomer.ontheway.core.data.local.AppDatabase/11.json").readText()
            val expected = Regex("\"createSql\": \"(CREATE TABLE IF NOT EXISTS [^\"]*trackingNumberId[^\"]*shelfCode[^\"]*)\"").find(schema)!!
                .groupValues[1].replace("\${TABLE_NAME}", "pickup_points").removePrefix("CREATE TABLE IF NOT EXISTS ")
            connection.prepare("SELECT sql FROM sqlite_master WHERE name = 'pickup_points'").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0).removePrefix("CREATE TABLE ")).isEqualTo(expected)
            }
        }
    }

    @Test
    fun `migration 12 to 13 marks existing pickup points as Israel Post's`() {
        open().use { connection ->
            connection.createV1Schema()
            AppDatabase.ALL_MIGRATIONS.filter { it.endVersion <= 12 }.forEach { it.migrate(connection) }
            connection.execSQL("INSERT INTO pickup_points (trackingNumberId, userId, name, notifiedAtEpochMillis) VALUES (1, 'me', 'Shop', 1000)")

            AppDatabase.MIGRATION_12_13.migrate(connection)

            assertThat(columns(connection, "pickup_points")["courier"]).isEqualTo(ColumnInfo("TEXT", true))
            connection.prepare("SELECT name, courier FROM pickup_points").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0)).isEqualTo("Shop")
                assertThat(stmt.getText(1)).isEqualTo("ISRAEL_POST")
            }
        }
    }

    @Test
    fun `full migration chain from 1 to latest preserves data`() {
        open().use { connection ->
            connection.createV1Schema()
            connection.execSQL(
                "INSERT INTO packages (id, userId, productName, normalizedStatus, isArchived, isStale, " +
                    "createdAtEpochMillis, lastUpdateAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 'Surviving Product', 'INFO_RECEIVED', 0, 0, 1000, 1000)",
            )
            connection.execSQL(
                "INSERT INTO tracking_numbers (id, userId, packageId, value, carrier, addedAtEpochMillis) VALUES " +
                    "(1, 'user@example.com', 1, 'RS123456789Y', 'ISRAEL_POST', 1000)",
            )

            for (migration in AppDatabase.ALL_MIGRATIONS) {
                migration.migrate(connection)
            }

            connection.prepare("SELECT productName FROM packages WHERE id = 1").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0)).isEqualTo("Surviving Product")
            }
            connection.prepare("SELECT value, trackerId, trackingProviderId FROM tracking_numbers WHERE id = 1").use { stmt ->
                assertThat(stmt.step()).isTrue()
                assertThat(stmt.getText(0)).isEqualTo("RS123456789Y")
                assertThat(stmt.isNull(1)).isTrue()
                assertThat(stmt.isNull(2)).isTrue()
            }
        }
    }
}
