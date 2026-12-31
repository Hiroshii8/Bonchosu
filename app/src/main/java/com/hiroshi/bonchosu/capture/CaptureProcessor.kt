package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.takesRupiah
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.TransactionEntity
import com.hiroshi.bonchosu.data.db.TxSource
import com.hiroshi.bonchosu.data.db.TxStatus
import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Turns one notification into (at most) one transaction:
 * flag check → parse → find/create wallet → de-duplicate → categorize → save (pending or confirmed).
 */
class CaptureProcessor(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val transactions: TransactionRepository,
) {
    // Banks often post the same notification twice in a row; serialize so the dedup check sees both.
    private val mutex = Mutex()

    /**
     * What happened to the notification, or null when it isn't from an app you picked (those are never read).
     */
    suspend fun handle(packageName: String, title: String, text: String, postTime: Long): CaptureOutcome? {
        val s = settings.current()
        // Only apps you picked are read; with none picked yet, nothing is.
        val apps = s.captureApps.orEmpty()
        if (apps.none { it.packageName == packageName }) return null
        if (!s.autoCaptureEnabled) return CaptureOutcome.OFF // feature flag: off means nothing is recorded

        val linked = apps.first { it.packageName == packageName }.walletId?.let { db.walletDao().get(it) }
        val parser = ParserRegistry.resolve(packageName, apps, linked?.type) ?: return null
        val parsed = parser.parse(title, text, postTime) ?: return CaptureOutcome.NOT_A_PAYMENT
        return mutex.withLock { save(parsed, s.autoSaveConfident, s.autoConfirmKnownMerchants, linked) }
    }

    private suspend fun save(p: ParsedCapture, autoSave: Boolean, autoKnown: Boolean, linked: WalletEntity?): CaptureOutcome {
        // Notifications are read as rupiah, so a linked wallet in another currency is passed over.
        val wallet = linked?.takeIf { it.takesRupiah } ?: walletFor(p)

        // Same wallet, type and amount within ±3 minutes = the same transaction
        // (a repeated notification, or something you already typed in by hand).
        if (db.transactionDao().countSimilar(wallet.id, p.type, p.amount, p.timestamp - DEDUP_WINDOW_MS, p.timestamp + DEDUP_WINDOW_MS) > 0) {
            return CaptureOutcome.DUPLICATE
        }

        val merchant = p.merchant?.let(MerchantKey::pretty)
        val hint = transactions.categoryHints().hint(p.type, merchant, p.rawText)
        val categoryId = hint.categoryId
        val confident = hint.sure && !p.transferCandidate

        // A merchant you marked "auto-confirm next time" skips review (unless it looks like a move between your own accounts);
        // an unknown merchant always waits for you, except with the older "save confident" switch on.
        val known = autoKnown && hint.autoConfirm && !p.transferCandidate
        val status = if (known || (autoSave && confident)) TxStatus.CONFIRMED else TxStatus.PENDING_REVIEW
        db.transactionDao().insert(
            TransactionEntity(
                type = p.type,
                amount = p.amount,
                walletId = wallet.id,
                categoryId = categoryId,
                occurredAt = p.timestamp,
                merchant = merchant,
                source = TxSource.NOTIFICATION,
                status = status,
                rawText = p.rawText,
            )
        )
        return if (status == TxStatus.CONFIRMED) CaptureOutcome.SAVED else CaptureOutcome.REVIEW
    }

    /** The wallet linked to this source, or a new one named after it (you set its starting balance later). */
    private suspend fun walletFor(p: ParsedCapture): WalletEntity {
        val dao = db.walletDao()
        dao.findByCaptureSource(p.source)?.let { return it }
        val id = dao.insert(WalletEntity(name = p.source, type = p.walletType, captureSource = p.source))
        return requireNotNull(dao.get(id))
    }

    companion object {
        const val DEDUP_WINDOW_MS = 3 * 60 * 1000L
    }
}
