package com.hiroshi.bonchosu.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.hiroshi.bonchosu.AndroidAppContainer
import com.hiroshi.bonchosu.BonchosuApplication

/** For the screens about notification capture, which only Android has. */
@Composable
fun androidContainer(): AndroidAppContainer = (LocalContext.current.applicationContext as BonchosuApplication).container
