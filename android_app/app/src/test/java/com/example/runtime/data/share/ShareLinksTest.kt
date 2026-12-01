package com.example.runtime.data.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareLinksTest {

    @Test
    fun readsWebLinks() {
        assertEquals(ShareTarget.Route("Ab_3-x"), ShareLinks.parse("https", "runtime.example.com", listOf("r", "Ab_3-x")))
        assertEquals(ShareTarget.Community(42), ShareLinks.parse("https", "runtime.example.com", listOf("s", "42")))
    }

    @Test
    fun readsAppSchemeLinks() {
        assertEquals(ShareTarget.Route("abc"), ShareLinks.parse("runtime", "r", listOf("abc")))
        assertEquals(ShareTarget.Community(7), ShareLinks.parse("runtime", "s", listOf("7")))
    }

    @Test
    fun ignoresAnythingElse() {
        assertNull(ShareLinks.parse("https", "host", listOf("r")))
        assertNull(ShareLinks.parse("https", "host", listOf("s", "abc")))
        assertNull(ShareLinks.parse("https", "host", listOf("s", "0")))
        assertNull(ShareLinks.parse("https", "host", listOf("r", "has space")))
        assertNull(ShareLinks.parse("https", "host", listOf("admin", "1")))
        assertNull(ShareLinks.parse("mailto", "r", listOf("abc")))
        assertNull(ShareLinks.parse(null, null, emptyList()))
    }

    @Test
    fun buildsLinksFromTheServerAddress() {
        assertEquals("https://runtime.example.com/r/abc", ShareLinks.url("/r/abc", "https://runtime.example.com/"))
        assertEquals("https://runtime.example.com/s/5", ShareLinks.communityUrl(5, "https://runtime.example.com/"))
    }
}
