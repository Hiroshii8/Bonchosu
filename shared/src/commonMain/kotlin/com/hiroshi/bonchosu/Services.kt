package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.ai.AiImage
import com.hiroshi.bonchosu.ai.ApiKeys
import com.hiroshi.bonchosu.backup.RestoreProblem
import com.hiroshi.bonchosu.data.settings.AiProvider
import com.hiroshi.bonchosu.platform.FileRef
import kotlinx.datetime.LocalDate

/* Services that each platform implements in its own way. */

/** Your AI API keys, stored encrypted. */
interface AiKeys : ApiKeys {
    fun hasKey(p: AiProvider): Boolean
    fun set(p: AiProvider, apiKey: String)
    fun clear(p: AiProvider)
}

/** The PDF is locked: ask for the password (many banks protect e-statements) and call again. */
class PasswordRequiredException : Exception()

/** Turns a PDF or image into text lines, on the device. */
interface StatementSource {
    suspend fun readLines(file: FileRef, password: String?): List<String>
}

/** What reading a receipt photo needs from the platform. */
interface PhotoReader {
    /** The text on the photo, read on the device. */
    suspend fun readText(file: FileRef): List<String>

    /** The photo as an upright, downscaled JPEG. */
    suspend fun image(file: FileRef): AiImage

    suspend fun dateTaken(file: FileRef): LocalDate?
}

class RestoreException(val problem: RestoreProblem) : Exception(problem.name)

interface Backups {
    suspend fun backup(target: FileRef)

    /** Checks the file and stages it. Nothing changes until the app restarts. */
    suspend fun stageRestore(source: FileRef)

    fun restartApp()
}

/** Reading the phone's payment notifications. Android only. */
interface CaptureAccess {
    fun applyFlag(enabled: Boolean)
    fun isAccessGranted(): Boolean
}

interface BudgetAlertSender {
    fun canNotify(): Boolean
    suspend fun check()
}
