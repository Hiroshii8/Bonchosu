package com.hiroshi.bonchosu.data.db

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import com.hiroshi.bonchosu.platform.FileRef
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hiroshi.bonchosu.backup.BackupManager
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Works in its own folder, so it never touches the app's real database or settings. */
@RunWith(AndroidJUnit4::class)
class AppDatabaseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val root = File(instrumentation.targetContext.cacheDir, "db-test").apply { deleteRecursively(); mkdirs() }
    private val context: Context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = File(root, "databases/$name").apply { parentFile?.mkdirs() }
        override fun getFilesDir() = File(root, "files").apply { mkdirs() }
        override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = scope) { File(root, "settings.preferences_pb") }
    )
    private var open: AppDatabase? = null

    private fun openDb(): AppDatabase = Room
        .databaseBuilder<AppDatabase>(context, DATABASE_NAME)
        .buildAppDatabase { "Tunai" }
        .also { open = it }

    @After
    fun tearDown() {
        open?.close()
        scope.cancel()
        root.deleteRecursively()
    }

    @Test
    fun aNewDatabaseIsSeeded(): Unit = runBlocking {
        val db = openDb()
        assertEquals(DefaultCategories.all.size, db.categoryDao().observeAll().first().size)
        val wallet = db.walletDao().get(1)!!
        assertEquals("Tunai", wallet.name)
        assertEquals("IDR", wallet.currency)
    }

    @Test
    fun aFailedTransactionWritesNothing(): Unit = runBlocking {
        val db = openDb()
        runCatching {
            db.withTransaction {
                db.walletDao().insert(WalletEntity(name = "rolled back", type = WalletType.BANK))
                error("stop")
            }
        }
        assertEquals(1, db.walletDao().observeActive().first().size)
    }

    @Test
    fun monthTotalsUseThePhonesTimeZone(): Unit = runBlocking {
        val db = openDb()
        // Half an hour into the month, local time: in UTC this is still the month before, east of Greenwich.
        val at = Periods.toMs(LocalDateTime(2026, 10, 1, 0, 30))
        db.transactionDao().insert(TransactionEntity(type = TxType.EXPENSE, amount = 500, walletId = 1, occurredAt = at))
        val totals = db.transactionDao().observeMonthTotals(0, Long.MAX_VALUE, Currency.IDR.code).first()
        assertEquals(listOf("2026-10"), totals.map { it.month })
    }

    @Test
    fun aBackupFromTheOldDatabaseLayerRestores(): Unit = runBlocking {
        val zip = File(root, "backup.zip")
        instrumentation.context.assets.open("backup-v7.zip").use { input -> zip.outputStream().use { input.copyTo(it) } }
        var db = openDb()
        BackupManager(context, db, settings).stageRestore(FileRef(Uri.fromFile(zip).toString()))
        db.close()

        assertTrue(BackupManager.applyPendingRestore(context, settings))
        db = openDb()

        assertRestored(db)
        assertEquals(Currency.USD, settings.current().baseCurrency)
        assertTrue(settings.current().hideBalances)
    }

    @Test
    fun aBackupMadeNowRestores(): Unit = runBlocking {
        var db = openDb()
        db.walletDao().insert(WalletEntity(name = "kept", type = WalletType.BANK))
        val zip = File(root, "new.zip")
        BackupManager(context, db, settings).backup(FileRef(Uri.fromFile(zip).toString()))
        db.walletDao().insert(WalletEntity(name = "added after the backup", type = WalletType.BANK))
        BackupManager(context, db, settings).stageRestore(FileRef(Uri.fromFile(zip).toString()))
        db.close()

        assertTrue(BackupManager.applyPendingRestore(context, settings))
        db = openDb()

        assertEquals(listOf("Tunai", "kept"), db.walletDao().observeActive().first().map { it.name }.sortedBy { it != "Tunai" })
    }

    private suspend fun assertRestored(db: AppDatabase) {
        assertEquals(2, db.walletDao().observeActive().first().size)
        val rows = db.transactionDao().observeConfirmed(0, Long.MAX_VALUE, null, "").first()
        assertEquals(listOf(1_250L, 35_000L, 5_000_000L), rows.map { it.amount }.sorted())
        assertEquals("Nasi goreng ☕", rows.first { it.amount == 35_000L }.note)
        assertEquals(1, db.transactionDao().observePending().first().size)
    }
}
