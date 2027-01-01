package com.hiroshi.bonchosu.data.db

import androidx.room.RoomDatabase
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

/** Runs [block] as one write transaction; DAO calls inside it use the same connection. An exception rolls it back. */
suspend fun <R> RoomDatabase.withTransaction(block: suspend () -> R): R =
    useWriterConnection { connection -> connection.immediateTransaction { block() } }
