package com.hiroshi.bonchosu.ui.screens

import org.jetbrains.compose.resources.StringResource
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import com.hiroshi.bonchosu.data.settings.ThemeMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.saveable.rememberSaveable
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.hiroshi.bonchosu.AndroidAppContainer
import com.hiroshi.bonchosu.BuildConfig
import com.hiroshi.bonchosu.data.settings.AppSettings
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.data.settings.AccentColor
import com.hiroshi.bonchosu.ui.components.Overline
import com.hiroshi.bonchosu.ui.theme.dynamicColorSupported
import com.hiroshi.bonchosu.ui.Routes
import com.hiroshi.bonchosu.ui.components.ScreenScaffold
import com.hiroshi.bonchosu.ui.components.SectionCard
import com.hiroshi.bonchosu.platform.androidContainer
import com.hiroshi.bonchosu.ui.theme.Brand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---------- Auto-capture setup (shown when the flag is turned on) ----------

@Composable
fun CaptureSetupScreen(nav: NavController) {
    val c = androidContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(c.captureController.isAccessGranted()) }
    LifecycleResumeEffect(Unit) {
        granted = c.captureController.isAccessGranted()
        onPauseOrDispose { }
    }
    // Turning the feature on enables the listener: until then Android doesn't even list the app under notification access.
    val turnOnAndAsk: () -> Unit = {
        scope.launch {
            c.settings.setAutoCapture(true)
            c.captureController.applyFlag(true)
            context.startActivity(c.captureController.accessSettingsIntent())
        }
    }
    // Nothing is read until apps are picked, so finishing set-up leads there when none are.
    val finish: () -> Unit = {
        scope.launch {
            c.settings.setAutoCapture(true)
            c.captureController.applyFlag(true)
            if (c.settings.current().captureApps.isNullOrEmpty()) {
                nav.navigate(Routes.CAPTURE_APPS) { popUpTo(Routes.CAPTURE_SETUP) { inclusive = true } }
            } else {
                nav.popBackStack()
            }
        }
    }

    ScreenScaffold(title = "", onBack = { nav.popBackStack() }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Before/after illustration: a bank notification becomes a categorised transaction.
            Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(color = Brand.Surface, shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(stringResource(Res.string.setup_sample_source), fontSize = 11.sp, color = Brand.Muted, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(Res.string.setup_sample_text), fontSize = 13.sp)
                        }
                    }
                    Surface(color = Brand.Surface, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(Res.string.setup_sample_result), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("−Rp 35.000", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(stringResource(Res.string.setup_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(Res.string.setup_body), color = MaterialTheme.colorScheme.onSurfaceVariant)

            Point(Icons.Default.Bolt, stringResource(Res.string.setup_point1_title), stringResource(Res.string.setup_point1_body))
            Point(Icons.Default.Lock, stringResource(Res.string.setup_point2_title), stringResource(Res.string.setup_point2_body))
            Point(Icons.Default.Check, stringResource(Res.string.setup_point3_title), stringResource(Res.string.setup_point3_body))

            if (granted) {
                Surface(color = Brand.AccentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.setup_done), color = Brand.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                }
                Button(onClick = finish, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(Res.string.done))
                }
            } else {
                Button(
                    onClick = turnOnAndAsk,
                    modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
                ) { Text(stringResource(Res.string.allow_access)) }
                // Phones only let apps installed from a store read notifications straight away.
                Text(stringResource(Res.string.setup_restricted_hint), fontSize = 13.sp, color = Brand.Muted)
                OutlinedButton(onClick = { nav.popBackStack() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.not_now)) }
            }
            Box(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Point(icon: ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = Brand.AccentSoft, modifier = Modifier.size(32.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = Brand.Accent, modifier = Modifier.size(16.dp)) }
        }
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(body, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
