package com.hiroshi.bonchosu.data.db

import androidx.room.Room
import platform.Foundation.NSHomeDirectory

fun openAppDatabase(defaultWalletName: () -> String): AppDatabase =
    Room.databaseBuilder<AppDatabase>(NSHomeDirectory() + "/Documents/" + DATABASE_NAME)
        .buildAppDatabase(defaultWalletName)
