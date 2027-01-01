package com.hiroshi.bonchosu.data.db

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import android.content.Context
import androidx.room.Room

/** The app's database, in the same file as always. */
fun openAppDatabase(context: Context): AppDatabase {
    val app = context.applicationContext
    return Room.databaseBuilder<AppDatabase>(app, DATABASE_NAME)
        .buildAppDatabase { runBlocking { getString(Res.string.default_wallet_cash) } }
}
