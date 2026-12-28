package org.schabi.newpipe

import com.grack.nanojson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoPipeReleaseTest {
    private fun parse(tag: String, file: String) = VideoPipeRelease.from(
        JsonParser.`object`().from(
            """{"tag_name":"$tag","assets":[{"browser_download_url":"https://x/notes.txt"},
                {"browser_download_url":"https://x/$file"}]}"""
        )
    )

    @Test
    fun `the number and the APK are found`() {
        assertEquals(
            VideoPipeRelease("0.29.3-12", 12, "https://x/VideoPipe-0.29.3-12.apk"),
            parse("v0.29.3-videopipe.12", "VideoPipe-0.29.3-12.apk")
        )
    }

    @Test
    fun `anything else is ignored`() {
        assertNull(parse("v0.29.3", "NewPipe.apk"))
        assertNull(parse("v0.29.3-videopipe.12", "source.zip"))
        assertNull(VideoPipeRelease.from(JsonParser.`object`().from("""{"message":"Not Found"}""")))
    }

    @Test
    fun `the number of the installed version is found`() {
        assertEquals(8, VideoPipeRelease.numberOf("0.29.3-8"))
        assertNull(VideoPipeRelease.numberOf("0.29.3"))
        assertNull(VideoPipeRelease.numberOf("0.29.3-dev"))
    }
}
