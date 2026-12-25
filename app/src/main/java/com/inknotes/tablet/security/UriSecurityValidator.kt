package com.inknotes.tablet.security

import android.content.Context
import android.net.Uri
import android.system.Os
import java.io.File

/**
 * Prevents malicious external intents from tricking InkNotes into reading its own private
 * internal files (`dataDir`) via `file://` URIs, app-internal authorities, or `/proc/self/fd`
 * symlink tricks.
 */
object UriSecurityValidator {

    fun validateExternalContentUri(context: Context, uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "content") return false

        val authority = uri.authority?.lowercase().orEmpty()
        if (authority.startsWith(context.packageName.lowercase())) {
            return false
        }

        val dataDirPath = runCatching { File(context.applicationInfo.dataDir).canonicalPath }.getOrNull()
        if (dataDirPath != null) {
            val safe = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    val resolved = Os.readlink("/proc/self/fd/${pfd.fd}")
                    val canonical = File(resolved).canonicalPath
                    !canonical.startsWith(dataDirPath)
                } ?: false
            }.getOrDefault(true) // some virtual Drive providers don't expose local filesystem links
            if (!safe) return false
        }
        return true
    }
}
