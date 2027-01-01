package com.hiroshi.bonchosu.data.db

import android.content.Context
import androidx.room.Room
import com.hiroshi.bonchosu.R

/** The app's database, in the same file as always. */
fun openAppDatabase(context: Context): AppDatabase {
    val app = context.applicationContext
    return Room.databaseBuilder<AppDatabase>(app, DATABASE_NAME)
        .buildAppDatabase { app.getString(R.string.default_wallet_cash) }
}
