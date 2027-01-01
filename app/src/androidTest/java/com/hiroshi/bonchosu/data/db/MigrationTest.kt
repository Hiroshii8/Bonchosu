package com.hiroshi.bonchosu.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import org.junit.Before
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses its own database file, so running it doesn't touch the app's real money.db. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        InstrumentationRegistry.getInstrumentation().targetContext.getDatabasePath(NAME),
        BundledSQLiteDriver(),
        AppDatabase::class,
    )

    @Before
    fun deleteOldDatabase() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(NAME)
    }

    @Test
    fun migrating1To2KeepsWalletsAndTransactions() {
        helper.createDatabase(1).apply {
            insert("wallets") {
                this["id"] = 1L; this["name"] = "Cash"; this["type"] = "CASH"; this["initialBalance"] = 5_000L
                this["currency"] = "IDR"; this["excludeFromTotal"] = 0; this["archived"] = 0; this["createdAt"] = 1L
            }
            insert("transactions") {
                this["id"] = 7L; this["type"] = "EXPENSE"; this["amount"] = 1_250L; this["walletId"] = 1L; this["occurredAt"] = 1L
                this["note"] = ""; this["source"] = "MANUAL"; this["status"] = "CONFIRMED"; this["excludeFromReport"] = 0; this["createdAt"] = 1L
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(2)

        assertEquals(listOf(5_000L), db.rows("SELECT initialBalance FROM wallets WHERE id = 1") { it.getLong(0) })
        assertEquals(listOf(1_250L), db.rows("SELECT amount FROM transactions WHERE id = 7") { it.getLong(0) })
        assertEquals(listOf(0L), db.rows("SELECT COUNT(*) FROM bills") { it.getLong(0) })
        db.close()
    }

    @Test
    fun migrating2To3GivesExistingBudgetsDefaultAlertLevels() {
        helper.createDatabase(2).apply {
            insert("budgets") {
                this["id"] = 3L; this["amount"] = 2_000_000L; this["period"] = "MONTHLY"
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(3)

        assertEquals(
            listOf(2_000_000L to "50,75,100"),
            db.rows("SELECT amount, alertLevels FROM budgets WHERE id = 3") { it.getLong(0) to it.getText(1) },
        )
        db.close()
    }

    @Test
    fun migrating3To4AddsKeywordRulesAndKeepsTransactions() {
        helper.createDatabase(3).apply {
            insert("wallets") {
                this["id"] = 1L; this["name"] = "Cash"; this["type"] = "CASH"; this["initialBalance"] = 0L
                this["currency"] = "IDR"; this["excludeFromTotal"] = 0; this["archived"] = 0; this["createdAt"] = 1L
            }
            insert("transactions") {
                this["id"] = 9L; this["type"] = "EXPENSE"; this["amount"] = 42_000L; this["walletId"] = 1L; this["occurredAt"] = 1L
                this["note"] = ""; this["source"] = "IMPORT"; this["status"] = "PENDING_REVIEW"; this["excludeFromReport"] = 0; this["createdAt"] = 1L
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(4)

        assertEquals(listOf(42_000L), db.rows("SELECT amount FROM transactions WHERE id = 9") { it.getLong(0) })
        assertEquals(listOf(0L), db.rows("SELECT COUNT(*) FROM keyword_rules") { it.getLong(0) })
        db.close()
    }

    @Test
    fun migrating6To7GivesBillsAndBudgetsTheirWalletsCurrency() {
        helper.createDatabase(6).apply {
            for ((id, currency) in listOf(1L to "IDR", 2L to "USD")) insert("wallets") {
                this["id"] = id; this["name"] = "w$id"; this["type"] = "BANK"; this["initialBalance"] = 0L
                this["currency"] = currency; this["excludeFromTotal"] = 0; this["archived"] = 0; this["createdAt"] = 1L
            }
            // Without a wallet, in rupiah, in dollars.
            for ((id, walletId) in listOf(1L to null, 2L to 1L, 3L to 2L)) {
                insert("budgets") {
                    this["id"] = id; this["amount"] = 20_000L; this["period"] = "MONTHLY"; this["walletId"] = walletId
                }
                insert("bills") {
                    this["id"] = id; this["merchant"] = "m"; this["occurredAt"] = 1L; this["total"] = 1_250L; this["paidByMe"] = 1
                    this["myShare"] = 1_250L; this["walletId"] = walletId; this["createdAt"] = 1L
                }
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(7)

        for ((table, amount) in listOf("budgets" to 20_000L, "bills" to 1_250L)) {
            val column = if (table == "bills") "total" else "amount"
            val rows = db.rows("SELECT currency, $column FROM $table ORDER BY id") { it.getText(0) to it.getLong(1) }
            assertEquals(listOf("IDR" to amount, "IDR" to amount, "USD" to amount), rows)
        }
        db.close()
    }

    /** One row from column names and values; columns left out take their default. */
    private fun SQLiteConnection.insert(table: String, values: MutableMap<String, Any?>.() -> Unit) {
        val row = LinkedHashMap<String, Any?>().apply(values).filterValues { it != null }
        prepare("INSERT INTO $table (${row.keys.joinToString()}) VALUES (${row.keys.joinToString { "?" }})").use { statement ->
            row.values.forEachIndexed { i, value ->
                when (value) {
                    is String -> statement.bindText(i + 1, value)
                    is Number -> statement.bindLong(i + 1, value.toLong())
                    else -> error("unsupported value: $value")
                }
            }
            statement.step()
        }
    }

    private fun <T> SQLiteConnection.rows(sql: String, read: (androidx.sqlite.SQLiteStatement) -> T): List<T> =
        prepare(sql).use { statement -> buildList { while (statement.step()) add(read(statement)) } }

    private companion object {
        const val NAME = "migration-test"
    }
}
