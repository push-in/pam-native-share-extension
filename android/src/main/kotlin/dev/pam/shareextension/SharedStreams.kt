package dev.pam.shareextension

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Process
import android.system.Os
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Opens a stream that another app shared (EXTRA_STREAM or clip data), for
 * IncomingShares and the legacy inbox alike.
 *
 * PamActivity is exported, so any app can send it an explicit SEND intent
 * whose stream points at this app's own files: a file:// path into its
 * private storage, or a content:// URI of one of its own providers. Opened
 * with this app's permissions, such a file would reach PHP as if the user
 * had shared it. So only content:// is accepted, and the opened file must
 * not belong to this app. The owner of the open descriptor is checked, not
 * the path, which a provider or a symlink can disguise (Android security
 * guide, "Content resolvers").
 */
internal object SharedStreams {
    fun open(context: Context, uri: Uri): InputStream {
        refusal(uri.scheme)?.let { throw SecurityException(it) }
        // The same call openInputStream() makes, so every provider that
        // served shares before still does.
        val asset = context.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: throw FileNotFoundException("Cannot open shared file")
        try {
            refusal(uri.scheme, Os.fstat(asset.fileDescriptor).st_uid, Process.myUid())?.let { throw SecurityException(it) }
            return asset.createInputStream()
        } catch (error: Throwable) {
            asset.close()
            throw error
        }
    }

    /** Why a shared stream is refused, or null when it may be copied. */
    fun refusal(scheme: String?, ownerUid: Int? = null, appUid: Int? = null): String? = when {
        scheme != ContentResolver.SCHEME_CONTENT -> "Only content:// shares are accepted"
        ownerUid != null && ownerUid == appUid -> "The shared file belongs to this app"
        else -> null
    }
}
