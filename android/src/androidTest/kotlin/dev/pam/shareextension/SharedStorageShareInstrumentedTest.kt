package dev.pam.shareextension

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import android.system.Os
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real shares mostly come from MediaStore (a gallery or a file manager
 * sharing a photo or a download). The file may be one this app saved to
 * shared storage itself, for example an image saved from a chat and then
 * shared back into it: that is a legitimate share, not the app's private
 * storage, and must still be copied.
 */
@RunWith(AndroidJUnit4::class)
class SharedStorageShareInstrumentedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun aDownloadTheAppSavedToSharedStorageIsCopied() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        assertSharedStorageItemIsCopied(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "text/plain", "txt")
    }

    @Test
    fun anImageTheAppSavedToSharedStorageIsCopied() {
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        assertSharedStorageItemIsCopied(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/png", "png")
    }

    private fun assertSharedStorageItemIsCopied(collection: Uri, mime: String, extension: String) {
        val resolver = context.contentResolver
        val bytes = "qa-154 ${System.nanoTime()}".toByteArray()
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "qa-154-${System.nanoTime()}.$extension")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
        }
        val uri = requireNotNull(resolver.insert(collection, values)) { "insert into $collection" }
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            val owner = requireNotNull(resolver.openFileDescriptor(uri, "r")).use { Os.fstat(it.fileDescriptor).st_uid }
            Log.i(TAG, "$uri owner=$owner appUid=${Process.myUid()} sdk=${Build.VERSION.SDK_INT}")
            val copied = try {
                SharedStreams.open(context, uri).use { it.readBytes() }
            } catch (error: SecurityException) {
                throw AssertionError("$uri refused (owner=$owner appUid=${Process.myUid()}): ${error.message}", error)
            }
            assertArrayEquals(bytes, copied)
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private companion object {
        const val TAG = "QA154"
    }
}
