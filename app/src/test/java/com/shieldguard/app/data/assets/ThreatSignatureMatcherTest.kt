package com.shieldguard.app.data.assets

import com.shieldguard.app.domain.model.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThreatSignatureMatcherTest {

    @Test
    fun `parses bundled threats json and performs case-insensitive O(1) lookup`() {
        val candidatePaths = listOf(
            File("src/main/assets/threats.json"),
            File("app/src/main/assets/threats.json"),
        )
        val jsonFile = candidatePaths.firstOrNull { it.exists() }
        assertNotNull("threats.json must exist in app/src/main/assets", jsonFile)

        val index = ThreatSignatureIndex.fromJsonString(jsonFile!!.readText())
        assertEquals(1, index.version)
        assertTrue(index.entryCount >= 10)

        val eicarHashUpper = "275A021BBFB6489E54D471899F7DB9D1663FC695EC2FE2A2C4538AABF651FD0F"
        val matched = index.match(eicarHashUpper)
        assertNotNull(matched)
        assertEquals("EICAR.Test.Signature", matched!!.name)
        assertEquals(Severity.CRITICAL, matched.severity)

        assertNull(index.match("0000000000000000000000000000000000000000000000000000000000000000"))
        assertNull(index.match(""))
    }
}
