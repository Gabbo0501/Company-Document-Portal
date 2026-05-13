package com.aiprocessingservice.services

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VideoProcessingServiceUnitTest {

    @Test
    fun `extractMultipleFrames should return empty list for invalid video bytes`() {
        val service = VideoProcessingService()

        val frames = service.extractMultipleFrames("not-a-video".toByteArray())

        assertTrue(frames.isEmpty())
    }

    @Test
    fun `extractMultipleFrames should return empty list for empty video bytes`() {
        val service = VideoProcessingService()

        val frames = service.extractMultipleFrames(ByteArray(0))

        assertTrue(frames.isEmpty())
    }
}
