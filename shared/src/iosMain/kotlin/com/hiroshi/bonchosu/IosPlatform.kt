@file:OptIn(ExperimentalForeignApi::class)

package com.hiroshi.bonchosu

import androidx.compose.runtime.Composable
import com.hiroshi.bonchosu.platform.AppLanguageSetting
import com.hiroshi.bonchosu.platform.Clipboard
import com.hiroshi.bonchosu.platform.FileRef
import com.hiroshi.bonchosu.platform.Notifications
import com.hiroshi.bonchosu.platform.Pickers
import com.hiroshi.bonchosu.platform.Platform
import com.hiroshi.bonchosu.platform.Sharing
import com.hiroshi.bonchosu.platform.Toasts
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.not_on_ios
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.preferredLanguages
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject

private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (true) top = top?.presentedViewController ?: return top
}

internal fun present(controller: UIViewController) {
    val top = topController() ?: return
    controller.popoverPresentationController?.sourceView = top.view
    top.presentViewController(controller, animated = true, completion = null)
}

internal fun shareSheet(items: List<Any>) = UIActivityViewController(activityItems = items, applicationActivities = null)

private class PickedDocuments(private val onPicked: (List<FileRef>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onPicked(didPickDocumentsAtURLs.mapNotNull { url -> (url as? NSURL)?.absoluteString?.let(::FileRef) })
    }
}

private class IosPickers(private val toasts: Toasts) : Pickers {
    /** The picker only holds its delegate weakly, so it is kept here. */
    private var delegate: PickedDocuments? = null

    private fun pickDocuments(mimeTypes: List<String>, multiple: Boolean, onPicked: (List<FileRef>) -> Unit) {
        // "Any file" types such as application/octet-stream must not grey out the others.
        val types = mimeTypes.mapNotNull { UTType.typeWithMIMEType(it) }.ifEmpty { listOf(UTTypeData) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        picker.allowsMultipleSelection = multiple
        picker.delegate = PickedDocuments(onPicked).also { delegate = it }
        present(picker)
    }

    @Composable
    private fun notYet(): () -> Unit {
        val message = stringResource(Res.string.not_on_ios)
        return { toasts.show(message) }
    }

    @Composable
    override fun openFile(mimeTypes: List<String>, onPicked: (FileRef) -> Unit): () -> Unit {
        // Reading photos isn't written for iOS yet.
        if (mimeTypes.any { it.startsWith("image/") }) return notYet()
        return { pickDocuments(mimeTypes, multiple = false) { files -> files.firstOrNull()?.let(onPicked) } }
    }

    @Composable
    override fun openFiles(mimeTypes: List<String>, onPicked: (List<FileRef>) -> Unit): () -> Unit = notYet()

    @Composable
    override fun createFile(mimeType: String, onPicked: (FileRef) -> Unit): (String) -> Unit =
        { name -> onPicked(FileRef(EXPORT + name)) }

    @Composable
    override fun pickPhotos(max: Int, onPicked: (List<FileRef>) -> Unit): () -> Unit = notYet()

    @Composable
    override fun takePhoto(onTaken: (FileRef, delete: () -> Unit) -> Unit): () -> Unit = notYet()
}

private object IosSharing : Sharing {
    override fun shareText(text: String) = present(shareSheet(listOf(text)))

    /** iOS can't send to a chosen app, so this is always the share sheet. */
    override fun shareFiles(appId: String, message: String, files: List<Pair<String, String>>, chooserTitle: String): Boolean {
        present(shareSheet(listOf<Any>(message) + files.map { (name, text) -> temporaryFile(name, text.encodeToByteArray()) }))
        return false
    }
}

private object IosClipboard : Clipboard {
    override fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }
}

private object IosToasts : Toasts {
    override fun show(text: String) {
        val alert = UIAlertController.alertControllerWithTitle(null, message = text, preferredStyle = UIAlertControllerStyleAlert)
        present(alert)
        MainScope().launch {
            delay(2_000)
            alert.dismissViewControllerAnimated(true, completion = null)
        }
    }
}

private fun openSystemSettings() {
    val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
}

/** iOS keeps the per-app language in the Settings app, so changing it goes there. */
private object IosLanguage : AppLanguageSetting {
    override val tag: String? get() = (NSLocale.preferredLanguages.firstOrNull() as? String)?.substringBefore('-')

    override fun set(tag: String?) = openSystemSettings()
}

private object IosNotifications : Notifications {
    @Composable
    override fun permissionRequest(onResult: (granted: Boolean) -> Unit): () -> Unit {
        val message = stringResource(Res.string.not_on_ios)
        return { IosToasts.show(message) }
    }

    override fun openSettings() = openSystemSettings()
}

fun iosPlatform() = Platform(
    appVersion = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "",
    hasNotificationCapture = false,
    pickers = IosPickers(IosToasts),
    sharing = IosSharing,
    clipboard = IosClipboard,
    toasts = IosToasts,
    language = IosLanguage,
    notifications = IosNotifications,
)
