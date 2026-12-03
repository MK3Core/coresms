package io.github.mk3core.coresms.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedUrisTest {

    private val own = "io.github.mk3core.coresms"

    @Test
    fun otherAppsFilesAreAllowed() {
        assertTrue(SharedUris.allowed("content", "media", own))
        assertTrue(SharedUris.allowed("content", "com.google.android.apps.photos.contentprovider", own))
        assertTrue(SharedUris.allowed("content", "com.example.fileprovider", own))
    }

    @Test
    fun messagesAndContactsAreRefused() {
        listOf("mms", "sms", "mms-sms", "telephony", "com.android.contacts", "contacts", "MMS").forEach {
            assertFalse(it, SharedUris.allowed("content", it, own))
        }
    }

    @Test
    fun ourOwnFilesAreRefused() {
        assertFalse(SharedUris.allowed("content", "$own.mmsfiles", own))
        assertFalse(SharedUris.allowed("content", own, own))
        assertFalse(SharedUris.allowed("content", "com.example.files;$own.mmsfiles", own))
        // A different app whose name merely starts the same way is fine.
        assertTrue(SharedUris.allowed("content", "${own}fake.files", own))
    }

    @Test
    fun onlyContentLinks() {
        assertFalse(SharedUris.allowed("file", null, own))
        assertFalse(SharedUris.allowed("https", "example.com", own))
        assertFalse(SharedUris.allowed(null, null, own))
        assertFalse(SharedUris.allowed("content", null, own))
        assertFalse(SharedUris.allowed("content", "", own))
    }
}
