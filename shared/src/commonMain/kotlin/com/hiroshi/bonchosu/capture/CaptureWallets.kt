package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.takesRupiah

/**
 * The picked apps that record into [wallet]: linked to it directly, or not linked to any wallet and recording into
 * the one created for them (named after the app).
 */
fun List<CaptureApp>.recordingInto(wallet: WalletEntity): List<CaptureApp> = filter { app ->
    wallet.takesRupiah && (app.walletId == wallet.id ||
        (app.walletId == null && wallet.captureSource != null &&
            (wallet.captureSource == app.label || wallet.captureSource == ParserRegistry.known(app.packageName)?.parser?.source)))
}
