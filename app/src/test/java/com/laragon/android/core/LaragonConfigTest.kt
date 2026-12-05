package com.laragon.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaragonConfigTest {

    @Test
    fun roundTripIniSerialization() {
        val original = LaragonSettings(
            language = "en",
            autoStartAll = true,
            autoVirtualHosts = false,
            autoCreateDatabase = true,
            hostnamePattern = "{name}.test",
            httpEnabled = true,
            httpPort = 8888,
            bindLan = true,
            smtpEnabled = false,
            smtpPort = 2525,
            phpProxyEnabled = true,
            phpProxyPort = 9090,
            mysqlEnabled = false,
            mysqlPort = 3307
        )

        val ini = LaragonConfig.toIni(original)
        val parsed = LaragonConfig.parseIni(ini)

        assertEquals(original, parsed)
    }

    @Test
    fun malformedIniFallsBackSafely() {
        val malformed = """
            [preferences]
            Lang=unknown
            AutoStartAll=invalid_bool
            [http]
            Port=80
            BindLan=0
            [mysql]
            Use=0
            # comment line
            invalid_line_without_equals
        """.trimIndent()

        val parsed = LaragonConfig.parseIni(malformed)
        assertEquals("id", parsed.language)
        assertFalse(parsed.autoStartAll)
        assertEquals(8080, parsed.httpPort)
        assertTrue(parsed.autoVirtualHosts)
        assertFalse(parsed.mysqlEnabled)
    }
}
