package com.hiroshi.bonchosu.data

import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.data.db.WalletEntity

// Rules for amounts and wallets with different currencies. There are no conversion rates, so an amount may never
// move from one currency to another. Pure, so they're unit-tested.

val WalletEntity.money: Currency get() = Currency.fromCode(currency)

/** Bank notifications, statements and receipt photos are read as rupiah, so only these wallets can take them. */
val WalletEntity.takesRupiah: Boolean get() = money == Currency.IDR

/** A transfer moves the same number out of one wallet and into the other, so both must share a currency. */
fun canTransfer(from: WalletEntity, to: WalletEntity): Boolean = from.id != to.id && from.money == to.money

/** The wallets to offer for an entry now in [selectedId]: active ones plus the selected one. */
fun walletChoices(all: List<WalletEntity>, selectedId: Long?): List<WalletEntity> =
    all.filter { !it.archived || it.id == selectedId }

/** Where a new entry starts: the wallet used last, or the first one if that's archived or gone. */
fun startingWallet(all: List<WalletEntity>, lastId: Long?): WalletEntity? =
    all.firstOrNull { it.id == lastId && !it.archived } ?: all.firstOrNull { !it.archived }
