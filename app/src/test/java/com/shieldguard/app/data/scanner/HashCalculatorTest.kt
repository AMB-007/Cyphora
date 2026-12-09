package com.shieldguard.app.data.scanner

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class HashCalculatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sha256 matches known empty vector`() = runTest {
        val calculator = HashCalculator(StandardTestDispatcher(testScheduler))
        val file = tempFolder.newFile("empty.bin")

        val digest = calculator.sha256(file)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            digest,
        )
    }

    @Test
    fun `sha256 matches standard EICAR test signature vector`() = runTest {
        val calculator = HashCalculator(StandardTestDispatcher(testScheduler))
        val eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*"
        val file = tempFolder.newFile("eicar.apk")
        file.writeText(eicar, Charsets.US_ASCII)

        val digest = calculator.sha256(file)
        assertEquals(
            "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f",
            digest,
        )
    }

    @Test
    fun `sha256 streams multi-buffer file larger than 8KB accurately`() = runTest {
        val calculator = HashCalculator(StandardTestDispatcher(testScheduler))
        val payload = ByteArray(25_000) { idx -> (idx % 251).toByte() }
        val file = tempFolder.newFile("large.apk")
        file.writeBytes(payload)

        val expected = HashCalculator.toLowerHex(
            MessageDigest.getInstance("SHA-256").digest(payload),
        )
        assertEquals(expected, calculator.sha256(file))
    }

    @Test
    fun `hashApkFiles hashes base and split APKs`() = runTest {
        val calculator = HashCalculator(StandardTestDispatcher(testScheduler))
        val base = tempFolder.newFile("base.apk").apply { writeText("base") }
        val split1 = tempFolder.newFile("split_config.arm64.apk").apply { writeText("split1") }

        val hashes = calculator.hashApkFiles(base.absolutePath, listOf(split1.absolutePath))
        assertEquals(2, hashes.size)
        assertEquals(base.absolutePath, hashes[0].path)
        assertEquals(split1.absolutePath, hashes[1].path)
    }
}
