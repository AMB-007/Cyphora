package com.shieldguard.app.data.scanner

import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.domain.model.YaraMatchMode
import com.shieldguard.app.domain.model.YaraPatternKind
import com.shieldguard.app.domain.model.YaraPatternSpec
import com.shieldguard.app.domain.model.YaraRuleSpec
import com.shieldguard.app.domain.model.YaraTargetScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class YaraRuleEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `matches hex wildcard ELF signature in assets and UTF-16LE manifest string`() {
        val scheduler = StandardTestDispatcher()
        val engine = YaraRuleEngine(scheduler, scheduler)

        val rules = listOf(
            YaraRuleSpec(
                id = "R-ELF",
                name = "Hidden ELF Dropper",
                family = "Dropper",
                severity = Severity.HIGH,
                description = "ELF magic inside assets",
                scopes = setOf(YaraTargetScope.ASSETS),
                mode = YaraMatchMode.ANY,
                patterns = listOf(
                    YaraPatternSpec("p1", YaraPatternKind.HEX, "7F 45 4C 46 ?? 01 01"),
                ),
            ),
            YaraRuleSpec(
                id = "R-AXML",
                name = "Suspicious Service String",
                family = "Monitor",
                severity = Severity.MEDIUM,
                description = "Manifest match across UTF-16LE string pool",
                scopes = setOf(YaraTargetScope.MANIFEST),
                mode = YaraMatchMode.ALL,
                patterns = listOf(
                    YaraPatternSpec("p1", YaraPatternKind.TEXT, "com.evil.SpyService"),
                ),
            ),
        )

        val entries = mapOf(
            "AndroidManifest.xml" to "com.evil.SpyService".toByteArray(Charsets.UTF_16LE),
            "assets/font_cache.bin" to byteArrayOf(0x00, 0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00),
        )

        val output = engine.scanInMemoryEntries(entries, rules)
        assertEquals(2, output.hits.size)
        assertTrue(output.signals.hasEmbeddedExecutableAsset)
    }

    @Test
    fun `ALL rule requires every pattern while clean APK produces zero hits`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engine = YaraRuleEngine(dispatcher, dispatcher)

        val smsBotRule = YaraRuleSpec(
            id = "R-SMS-BOT",
            name = "SMS Exfiltration",
            family = "SmsSpy",
            severity = Severity.CRITICAL,
            description = "Telegram + SMS PDU",
            scopes = setOf(YaraTargetScope.DEX, YaraTargetScope.ASSETS),
            mode = YaraMatchMode.ALL,
            patterns = listOf(
                YaraPatternSpec("tg", YaraPatternKind.REGEX, "api\\.telegram\\.org/bot[0-9]{6,}:"),
                YaraPatternSpec("pdu", YaraPatternKind.TEXT, "createFromPdu"),
            ),
        )

        // Only 1 of 2 patterns present -> should NOT trigger ALL rule
        val partialApk = tempFolder.newFile("partial.apk")
        ZipOutputStream(FileOutputStream(partialApk)).use { zos ->
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("android.telephony.SmsMessage createFromPdu".toByteArray())
            zos.closeEntry()
        }
        val partialOut = engine.scanApkFile(partialApk, listOf(smsBotRule))
        assertTrue(partialOut.hits.isEmpty())
        assertFalse(partialOut.signals.hasEmbeddedExecutableAsset)

        // Both patterns present -> triggers rule
        val maliciousApk = tempFolder.newFile("malicious.apk")
        ZipOutputStream(FileOutputStream(maliciousApk)).use { zos ->
            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("createFromPdu https://api.telegram.org/bot1234567:AAFakeToken InMemoryDexClassLoader".toByteArray())
            zos.closeEntry()
        }
        val hitOut = engine.scanApkFile(maliciousApk, listOf(smsBotRule))
        assertEquals(1, hitOut.hits.size)
        assertEquals("R-SMS-BOT", hitOut.hits.single().ruleId)
        assertTrue(hitOut.signals.hasDynamicDexLoader)
    }
}
