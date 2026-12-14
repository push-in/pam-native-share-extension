package dev.pam.shareextension

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SharedStreamsTest {
    @Test
    fun onlyContentUrisOfAnotherOwnerAreCopied() {
        // Before opening: the scheme alone.
        assertNull(SharedStreams.refusal("content"))
        for (scheme in listOf("file", "android.resource", "https", "CONTENT", null)) {
            assertNotNull("$scheme", SharedStreams.refusal(scheme))
        }
        // After opening: the owner of the open descriptor.
        assertNull(SharedStreams.refusal("content", ownerUid = 0, appUid = 10_123))
        assertNull(SharedStreams.refusal("content", ownerUid = 10_045, appUid = 10_123))
        assertNotNull(SharedStreams.refusal("content", ownerUid = 10_123, appUid = 10_123))
    }
}
