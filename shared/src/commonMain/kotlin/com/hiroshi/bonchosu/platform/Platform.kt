package com.hiroshi.bonchosu.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/*
 * Everything the shared screens ask the operating system to do. Each platform implements these.
 * Haptics need no interface of our own: Compose's LocalHapticFeedback already works on both.
 */

/** A file the user picked. Only the platform that made it knows how to open [uri]. */
data class FileRef(val uri: String)

interface FileAccess {
    /** The whole file, or null when it can't be opened or is larger than [maxBytes]. */
    suspend fun read(file: FileRef, maxBytes: Int): ByteArray?

    suspend fun write(file: FileRef, bytes: ByteArray)
}

/** System pickers. Each returns the function that opens one; nothing is called back if the user cancels. */
interface Pickers {
    @Composable
    fun openFile(mimeTypes: List<String>, onPicked: (FileRef) -> Unit): () -> Unit

    @Composable
    fun openFiles(mimeTypes: List<String>, onPicked: (List<FileRef>) -> Unit): () -> Unit

    /** Call the result with the suggested file name. */
    @Composable
    fun createFile(mimeType: String, onPicked: (FileRef) -> Unit): (String) -> Unit

    @Composable
    fun pickPhotos(max: Int, onPicked: (List<FileRef>) -> Unit): () -> Unit

    /** The camera. [onTaken] gets the photo and a function that deletes it once it has been read. */
    @Composable
    fun takePhoto(onTaken: (FileRef, delete: () -> Unit) -> Unit): () -> Unit
}

interface Sharing {
    fun shareText(text: String)

    /**
     * Hands [message] and [files] (name to text) to the app [appId], or to the share sheet if it isn't installed.
     * Returns true when that app opened.
     */
    fun shareFiles(appId: String, message: String, files: List<Pair<String, String>>, chooserTitle: String): Boolean
}

interface Clipboard {
    fun copy(text: String)
}

interface Toasts {
    fun show(text: String)
}

/** The in-app language. */
interface AppLanguageSetting {
    /** "en", "in", or null to follow the phone. */
    val tag: String?

    fun set(tag: String?)
}

interface Notifications {
    /** Returns the function that asks for permission, opening the system's settings where it can't ask. */
    @Composable
    fun permissionRequest(onResult: (granted: Boolean) -> Unit): () -> Unit

    fun openSettings()
}

class Platform(
    val appVersion: String,
    /** Whether payments can be read from notifications: Android only. */
    val hasNotificationCapture: Boolean,
    val pickers: Pickers,
    val sharing: Sharing,
    val clipboard: Clipboard,
    val toasts: Toasts,
    val language: AppLanguageSetting,
    val notifications: Notifications,
)

val LocalPlatform = staticCompositionLocalOf<Platform> { error("No Platform provided") }

/** The system back button or gesture. Nothing to do on iOS. */
@Composable
expect fun BackHandler(onBack: () -> Unit)

/** Writes a warning to the system log. Never pass anything from the user's data. */
expect fun logWarning(tag: String, message: String, error: Throwable)
