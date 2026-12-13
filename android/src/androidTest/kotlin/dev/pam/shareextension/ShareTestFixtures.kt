package dev.pam.shareextension

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Holds a share intent for the legacy ShareExtensionModule, which reads `activity.intent`. */
class ShareTestActivity : Activity()

/**
 * Serves two files through content:// URIs of the test APK:
 * - `foreign`: `/system/etc/hosts`, owned by root, so another owner's file,
 *   as a gallery, a file manager or another app shares it;
 * - `own`: a file in this app's private storage ([OWN_FILE]).
 */
class ShareTestFilesProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "text/plain"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
        addRow(arrayOf<Any?>(uri.lastPathSegment, file(uri).length()))
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    private fun file(uri: Uri): File = when (uri.lastPathSegment) {
        "foreign" -> FOREIGN_FILE
        "own" -> File(requireNotNull(context).filesDir, OWN_FILE)
        else -> throw FileNotFoundException(uri.toString())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "dev.pam.shareextension.test.files"
        const val OWN_FILE = "private-token.txt"
        val FOREIGN_FILE = File("/system/etc/hosts")

        fun uri(name: String): Uri = Uri.parse("content://$AUTHORITY/$name")
    }
}
