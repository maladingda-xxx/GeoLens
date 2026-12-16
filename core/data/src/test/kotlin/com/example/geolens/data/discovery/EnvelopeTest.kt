package com.example.geolens.data.discovery

import java.io.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EnvelopeTest {
    @Test fun roundTripAndRejectChanges() = runBlocking {
        val password = "not-a-real-secret".toCharArray()
        val output = ByteArrayOutputStream()
        Envelope.write(output, password, 2) { "private record $it".toByteArray() }
        val payload = output.toByteArray()
        assertFalse(payload.toString(Charsets.UTF_8).contains("private record"))
        val seen = mutableListOf<String>()
        Envelope.read(payload.inputStream(), password) { seen.add(it.toString(Charsets.UTF_8)) }
        assertEquals(listOf("private record 0", "private record 1"), seen)
        val broken = payload.copyOf()
        broken[broken.lastIndex] = (broken.last().toInt() xor 1).toByte()
        assertTrue(runCatching { Envelope.read(broken.inputStream(), password) {} }.isFailure)
        assertTrue(runCatching { Envelope.read(payload.inputStream(), "different-password".toCharArray()) {} }.isFailure)
        assertTrue(runCatching { Envelope.read(payload.dropLast(2).toByteArray().inputStream(), password) {} }.isFailure)
    }
}
