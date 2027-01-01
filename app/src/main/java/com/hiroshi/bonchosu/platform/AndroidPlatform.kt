package com.hiroshi.bonchosu.platform

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.os.LocaleListCompat
import com.hiroshi.bonchosu.BuildConfig
import java.io.File

/** [context] must be the activity, so that screens, dialogs and toasts open from it. */
@Composable
fun rememberAndroidPlatform(): Platform {
    val context = LocalContext.current
    return remember(context) {
        val clipboard = AndroidClipboard(context)
        val toasts = AndroidToasts(context)
        Platform(
            appVersion = BuildConfig.VERSION_NAME,
            hasNotificationCapture = true,
            pickers = AndroidPickers(),
            sharing = AndroidSharing(context),
            clipboard = clipboard,
            toasts = toasts,
            language = AndroidLanguage,
            notifications = AndroidNotifications(context),
        )
    }
}

private fun Uri.ref() = FileRef(toString())

private fun receiptFile(context: Context): File =
    File(context.cacheDir, "receipts").apply { mkdirs() }.let { File(it, "receipt.jpg") }

private fun fileUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

private class AndroidPickers : Pickers {
    @Composable
    override fun openFile(mimeTypes: List<String>, onPicked: (FileRef) -> Unit): () -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { onPicked(it.ref()) } }
        return { launcher.launch(mimeTypes.toTypedArray()) }
    }

    @Composable
    override fun openFiles(mimeTypes: List<String>, onPicked: (List<FileRef>) -> Unit): () -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> onPicked(uris.map { it.ref() }) }
        return { launcher.launch(mimeTypes.toTypedArray()) }
    }

    @Composable
    override fun createFile(mimeType: String, onPicked: (FileRef) -> Unit): (String) -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri -> uri?.let { onPicked(it.ref()) } }
        return { name -> launcher.launch(name) }
    }

    // The photo picker needs no storage permission and lets you tick many photos at once.
    @Composable
    override fun pickPhotos(max: Int, onPicked: (List<FileRef>) -> Unit): () -> Unit {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max)) { uris -> onPicked(uris.map { it.ref() }) }
        return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }

    @Composable
    override fun takePhoto(onTaken: (FileRef, delete: () -> Unit) -> Unit): () -> Unit {
        val context = LocalContext.current
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
            val file = receiptFile(context)
            if (taken) onTaken(Uri.fromFile(file).ref()) { file.delete() } else file.delete()
        }
        return { launcher.launch(fileUri(context, receiptFile(context))) }
    }
}

private class AndroidSharing(private val context: Context) : Sharing {
    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, null))
    }

    override fun shareFiles(appId: String, message: String, files: List<Pair<String, String>>, chooserTitle: String): Boolean {
        val dir = File(context.cacheDir, "ai-share").apply { deleteRecursively(); mkdirs() } // only the latest share is kept
        val uris = files.map { (name, text) -> fileUri(context, File(dir, name).apply { writeText(text) }) }
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            putExtra(Intent.EXTRA_TEXT, message)
            // Read access for the receiving app, for every file (ClipData carries the grant on multiple URIs).
            clipData = ClipData.newUri(context.contentResolver, files.first().first, uris.first())
                .apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(Intent(send).setPackage(appId))
            true
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent.createChooser(send, chooserTitle))
            false
        }
    }
}

private class AndroidClipboard(private val context: Context) : Clipboard {
    override fun copy(text: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("Bonchosu", text))
    }
}

private class AndroidToasts(private val context: Context) : Toasts {
    override fun show(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}

/** AppCompat stores the choice and recreates the screen in the new language. */
private object AndroidLanguage : AppLanguageSetting {
    override val tag: String? get() = AppCompatDelegate.getApplicationLocales()[0]?.language

    override fun set(tag: String?) = AppCompatDelegate.setApplicationLocales(
        tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList()
    )
}

private class AndroidNotifications(private val context: Context) : Notifications {
    @Composable
    override fun permissionRequest(onResult: (granted: Boolean) -> Unit): () -> Unit {
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
        return {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                // Older Android has no prompt: take the choice and show the system's settings.
                onResult(true)
                openSettings()
            }
        }
    }

    override fun openSettings() = context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
}
