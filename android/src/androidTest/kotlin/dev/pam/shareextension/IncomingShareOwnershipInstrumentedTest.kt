package dev.pam.shareextension

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.pam.nativeapp.modules.ModuleCompletion
import dev.pam.nativeapp.modules.ModuleResultStatus
import dev.pam.nativeapp.protocol.WireMap
import dev.pam.nativeapp.protocol.WireValue
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a SEND intent's EXTRA_STREAM brings into the app's share flow, on
 * both paths: IncomingShares (PamIncomingShares) and the legacy inbox
 * (ShareExtensionModule). PamActivity is exported, so any app can send it
 * an explicit SEND intent; the plugin's entry points are called here the way
 * the host forwards that intent to them.
 */
@RunWith(AndroidJUnit4::class)
class IncomingShareOwnershipInstrumentedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun deleteCopies() {
        File(context.filesDir, "pam-files").deleteRecursively()
        File(context.filesDir, "pam-share-inbox").deleteRecursively()
        File(context.filesDir, ShareTestFilesProvider.OWN_FILE).delete()
        context.deleteSharedPreferences(PREFERENCES)
    }

    /** A real share: a file that another owner serves through content://. */
    @Test
    fun anotherOwnersFileIsCopiedOnBothPaths() {
        val uri = ShareTestFilesProvider.uri("foreign")
        val share = incomingShare(uri)
        assertEquals("available: $share", true, (share["available"] as? WireValue.Flag)?.value)
        val files = JSONArray((share["files"] as WireValue.Text).value)
        assertEquals("one file: $files", 1, files.length())
        val copied = File(context.filesDir, "pam-files/" + files.getJSONObject(0).getString("path"))
        assertArrayEquals(ShareTestFilesProvider.FOREIGN_FILE.readBytes(), copied.readBytes())
        PamIncomingShares.release(context, (share["eventId"] as WireValue.Text).value)

        val (status, result) = legacyDrain(uri)
        assertEquals("legacy drain: ${String(result)}", ModuleResultStatus.SUCCESS, status)
        val rows = JSONArray((WireMap.decode(result)["json"] as WireValue.Text).value)
        assertEquals("one legacy row: $rows", 1, rows.length())
        assertEquals(3, rows.getJSONObject(0).getInt("kind"))
    }

    /**
     * The app's own private file by file:// (here its shared preferences, where
     * Storage keeps values such as tokens): never part of a share.
     */
    @Test
    fun theAppsOwnFileUrlIsRefusedOnBothPaths() {
        assertTrue(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putString("token", "secret").commit())
        val file = File(context.dataDir, "shared_prefs/$PREFERENCES.xml")
        assertTrue("$file exists", file.isFile)
        assertRefusedOnBothPaths(Uri.fromFile(file))
    }

    /**
     * The app's own private file through a content:// provider of the app
     * itself: refused by the owner of the opened file, not by its URI.
     */
    @Test
    fun theAppsOwnFileThroughItsOwnProviderIsRefusedOnBothPaths() {
        File(context.filesDir, ShareTestFilesProvider.OWN_FILE).writeText("secret")
        assertRefusedOnBothPaths(ShareTestFilesProvider.uri("own"))
    }

    /** COPY_FAILED (2) and no file for IncomingShares; a failed drain and no copy for the legacy inbox. */
    private fun assertRefusedOnBothPaths(uri: Uri) {
        val share = incomingShare(uri)
        assertEquals("available: $share", false, (share["available"] as? WireValue.Flag)?.value)
        assertEquals("errorCode: $share", COPY_FAILED, (share["errorCode"] as? WireValue.Integer)?.value)
        val eventId = (share["eventId"] as WireValue.Text).value
        assertFalse("files kept for $eventId", File(context.filesDir, "pam-files/imports/incoming/$eventId").exists())

        val (status, result) = legacyDrain(uri)
        assertEquals("legacy drain: ${String(result)}", ModuleResultStatus.FAILURE, status)
        assertEquals(
            "legacy inbox copies",
            emptyList<String>(),
            File(context.filesDir, "pam-share-inbox").list().orEmpty().toList(),
        )
    }

    /** IncomingShares: what PHP receives for an explicit SEND with this stream. */
    private fun incomingShare(uri: Uri): Map<String, WireValue> {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
        val payload = AtomicReference<ByteArray>()
        val done = CountDownLatch(1)
        PamIncomingShares.reportOpened(context, intent)
        PamIncomingShares.next(ModuleCompletion { _, bytes ->
            payload.set(bytes)
            done.countDown()
        })
        assertTrue("the share was never delivered", done.await(15, TimeUnit.SECONDS))
        return WireMap.decode(payload.get())
    }

    /** The legacy inbox: drain() reads the Activity's own intent (a wire map on success, a message on failure). */
    private fun legacyDrain(uri: Uri): Pair<ModuleResultStatus, ByteArray> {
        val intent = Intent(context, ShareTestActivity::class.java)
            .setAction(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
        val outcome = AtomicReference<Pair<ModuleResultStatus, ByteArray>>()
        val done = CountDownLatch(1)
        ActivityScenario.launch<ShareTestActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                ShareExtensionModule(activity).invoke("drain", ByteArray(0)) { status, bytes ->
                    outcome.set(status to bytes)
                    done.countDown()
                }
            }
            assertTrue("the legacy drain never completed", done.await(15, TimeUnit.SECONDS))
        }
        return outcome.get()
    }

    private companion object {
        const val PREFERENCES = "pam-share-test"
        const val COPY_FAILED = 2L
    }
}
