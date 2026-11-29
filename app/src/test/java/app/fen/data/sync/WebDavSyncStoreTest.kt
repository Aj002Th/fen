package app.fen.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class WebDavSyncStoreTest {

    private fun store(endpoint: String) = WebDavSyncStore(
        WebDavConfig(endpoint = endpoint, username = "u"),
    )

    @Test
    fun levelsGoFromRootToTargetOneSegmentAtATime() {
        val levels = store("https://dav.example.com/dav/fen/").directoryLevels()

        assertEquals(
            listOf(
                "https://dav.example.com/dav/",
                "https://dav.example.com/dav/fen/",
            ),
            levels,
        )
    }

    @Test
    fun levelsKeepChineseSegmentsEncodedOnce() {
        val levels = store("https://dav.jianguoyun.com/dav/我的坚果云/fen/").directoryLevels()

        assertEquals(
            listOf(
                "https://dav.jianguoyun.com/dav/",
                "https://dav.jianguoyun.com/dav/%E6%88%91%E7%9A%84%E5%9D%9A%E6%9E%9C%E4%BA%91/",
                "https://dav.jianguoyun.com/dav/%E6%88%91%E7%9A%84%E5%9D%9A%E6%9E%9C%E4%BA%91/fen/",
            ),
            levels,
        )
    }

    @Test
    fun levelsDoNotDoubleEncodePastedEncodedUrl() {
        val encoded = "https://dav.example.com/dav/%E4%B8%AD%E6%96%87/fen/"

        val levels = store(encoded).directoryLevels()

        assertEquals(
            listOf(
                "https://dav.example.com/dav/",
                "https://dav.example.com/dav/%E4%B8%AD%E6%96%87/",
                "https://dav.example.com/dav/%E4%B8%AD%E6%96%87/fen/",
            ),
            levels,
        )
    }

    @Test
    fun fileEndpointIsNotCreated() = kotlinx.coroutines.runBlocking {
        val created = store("https://dav.example.com/dav/fen-sync.json").ensureDirectory()

        assertEquals(false, created)
    }

    @Test
    fun privilegeWithWriteIsWritable() {
        val xml = """
            <d:multistatus xmlns:d="DAV:"><d:response><d:propstat><d:prop>
            <d:current-user-privilege-set>
              <d:privilege><d:read/></d:privilege>
              <d:privilege><d:write/></d:privilege>
            </d:current-user-privilege-set>
            </d:prop></d:propstat></d:response></d:multistatus>
        """.trimIndent()

        assertEquals(Writability.WRITABLE, store("https://x.test/fen/").writabilityFrom(xml))
    }

    @Test
    fun privilegeWithoutWriteIsReadOnly() {
        val xml = """
            <d:multistatus xmlns:d="DAV:"><d:response><d:propstat><d:prop>
            <d:current-user-privilege-set>
              <d:privilege><d:read/></d:privilege>
            </d:current-user-privilege-set>
            </d:prop></d:propstat></d:response></d:multistatus>
        """.trimIndent()

        assertEquals(Writability.READ_ONLY, store("https://x.test/fen/").writabilityFrom(xml))
    }

    @Test
    fun unimplementedPrivilegePropertyIsUnknownNotReadOnly() {
        // WsgiDAV 会把没实现的属性原样回一个 404 的空元素。
        val xml = """
            <ns0:multistatus xmlns:ns0="DAV:"><ns0:response><ns0:propstat><ns0:prop>
            <ns0:getetag /><ns0:current-user-privilege-set />
            </ns0:prop><ns0:status>HTTP/1.1 404 Not Found</ns0:status></ns0:propstat>
            </ns0:response></ns0:multistatus>
        """.trimIndent()

        assertEquals(Writability.UNKNOWN, store("https://x.test/fen/").writabilityFrom(xml))
    }
}
