package com.hiroshi.bonchosu.data.db

import androidx.room.migration.AutoMigrationSpec
import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.hiroshi.bonchosu.core.dates.nowMs
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WalletEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        BudgetEntity::class,
        RecurringEntity::class,
        MerchantRuleEntity::class,
        BillEntity::class,
        BillPersonEntity::class,
        BillItemEntity::class,
        BillItemShareEntity::class,
        BillChargeEntity::class,
        KeywordRuleEntity::class,
        AiReviewEntity::class,
        AiInsightEntity::class,
    ],
    version = 7,
    exportSchema = true,
    // 3 → 4 adds keyword_rules (your own category words). 4 → 5 adds ai_reviews and ai_insights.
    // 5 → 6 adds merchant_rules.autoConfirm (auto-confirm only merchants you said yes to).
    // 6 → 7 adds bills.currency and budgets.currency, filled in from their wallets.
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7, spec = FillCurrencies::class),
    ],
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun walletDao(): WalletDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringDao(): RecurringDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun keywordRuleDao(): KeywordRuleDao
    abstract fun atomicDao(): AtomicDao
    abstract fun billDao(): BillDao
    abstract fun aiDao(): AiDao
}

/** Bills and budgets take their wallet's currency; those without a wallet stay in rupiah, the only one there was. */
class FillCurrencies : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        for (table in listOf("bills", "budgets")) {
            connection.execSQL(
                "UPDATE $table SET currency = (SELECT w.currency FROM wallets w WHERE w.id = $table.walletId) " +
                    "WHERE walletId IN (SELECT id FROM wallets)"
            )
        }
    }
}

/** Built-in categories. The key picks the translated label; colorIndex picks the palette entry. */
object DefaultCategories {
    data class Def(val key: String, val type: CategoryType, val englishName: String, val colorIndex: Int)

    val all = listOf(
        Def("food", CategoryType.EXPENSE, "Food & Drink", 0),
        Def("groceries", CategoryType.EXPENSE, "Groceries", 1),
        Def("transport", CategoryType.EXPENSE, "Transport", 2),
        Def("shopping", CategoryType.EXPENSE, "Shopping", 3),
        Def("bills", CategoryType.EXPENSE, "Bills & Utilities", 4),
        Def("entertainment", CategoryType.EXPENSE, "Entertainment", 5),
        Def("health", CategoryType.EXPENSE, "Health", 6),
        Def("education", CategoryType.EXPENSE, "Education", 7),
        Def("family", CategoryType.EXPENSE, "Family", 8),
        Def("gifts", CategoryType.EXPENSE, "Gifts & Donations", 9),
        Def("fees", CategoryType.EXPENSE, "Fees & Charges", 4),
        Def("other_expense", CategoryType.EXPENSE, "Other", 10),
        Def("salary", CategoryType.INCOME, "Salary", 11),
        Def("bonus", CategoryType.INCOME, "Bonus", 11),
        Def("business", CategoryType.INCOME, "Business", 2),
        Def("interest", CategoryType.INCOME, "Interest", 1),
        Def("gift_received", CategoryType.INCOME, "Gifts received", 9),
        Def("other_income", CategoryType.INCOME, "Other income", 10),
    )
}

/** Room generates the actual for each platform. */
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

const val DATABASE_NAME = "money.db"

/**
 * The setup every platform shares. [defaultWalletName] is asked once, when the database is first created.
 * No destructive fallback: a schema change without a migration should crash, never wipe your money data.
 */
fun RoomDatabase.Builder<AppDatabase>.buildAppDatabase(defaultWalletName: () -> String): AppDatabase =
    setDriver(BundledSQLiteDriver())
        .addCallback(SeedCallback(defaultWalletName))
        .build()

private class SeedCallback(private val defaultWalletName: () -> String) : RoomDatabase.Callback() {
    override fun onCreate(connection: SQLiteConnection) {
        connection.prepare("INSERT INTO categories (name, type, builtinKey, colorIndex, archived) VALUES (?, ?, ?, ?, 0)").use { insert ->
            DefaultCategories.all.forEach { def ->
                insert.bindText(1, def.englishName)
                insert.bindText(2, def.type.name)
                insert.bindText(3, def.key)
                insert.bindLong(4, def.colorIndex.toLong())
                insert.step()
                insert.reset()
            }
        }
        connection.prepare(
            "INSERT INTO wallets (name, type, initialBalance, currency, excludeFromTotal, archived, createdAt) " +
                "VALUES (?, ?, 0, 'IDR', 0, 0, ?)"
        ).use { insert ->
            insert.bindText(1, defaultWalletName())
            insert.bindText(2, WalletType.CASH.name)
            insert.bindLong(3, nowMs())
            insert.step()
        }
    }
}
