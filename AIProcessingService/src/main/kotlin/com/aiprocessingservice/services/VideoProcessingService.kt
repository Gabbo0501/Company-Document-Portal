package com.aiprocessingservice.services

import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.Java2DFrameConverter
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

@Service
class VideoProcessingService {

    private val logger: Logger = LoggerFactory.getLogger(VideoProcessingService::class.java)

    fun extractMultipleFrames(videoBytes: ByteArray): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        val tempFile = File.createTempFile("video_temp_", ".mp4")

        try {
            tempFile.writeBytes(videoBytes)

            FFmpegFrameGrabber(tempFile).use { grabber ->
                grabber.start()

                val durationSeconds = grabber.lengthInTime / 1_000_000.0
                logger.debug("\n\t[DEBUG] [video_processing] Video duration: {}s, codec: {}, resolution: {}x{}", durationSeconds, grabber.videoCodecName, grabber.imageWidth, grabber.imageHeight)

                if(durationSeconds <= 0) {
                    logger.warn("\n\t[WARN] [video_processing] Could not determine video duration")
                    return emptyList()
                }

                val percentages = listOf(0.10, 0.50, 0.90)
                val converter = Java2DFrameConverter()

                for(pct in percentages) {
                    val targetMicros = (durationSeconds * pct * 1_000_000)
                        .toLong()
                        .coerceAtMost((grabber.lengthInTime * 0.95).toLong())
                        .coerceAtLeast(0L)

                    try {
                        grabber.setTimestamp(targetMicros)

                        val frame = grabber.grabImage()
                        if(frame == null) {
                            logger.warn("\n\t[WARN] [video_processing] Null frame at {}%", (pct * 100).toInt())
                            continue
                        }

                        val bufferedImage = converter.convert(frame)
                        if(bufferedImage == null) {
                            logger.warn("\n\t[WARN] [video_processing] Could not convert frame at {}%", (pct * 100).toInt())
                            continue
                        }

                        val baos = ByteArrayOutputStream()
                        ImageIO.write(bufferedImage, "jpg", baos)
                        frames.add(baos.toByteArray())

                        logger.debug("\n\t[DEBUG] [video_processing] Extracted frame at {}% ({}s)", (pct * 100).toInt(), targetMicros / 1_000_000.0)
                    } catch (e: Exception) {
                        logger.warn("\n\t[WARN] [video_processing] Could not extract frame at {}%: {}", (pct * 100).toInt(), e.message)
                    }
                }

                grabber.stop()
            }

        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [video_processing] Critical error during video processing", e)
        } finally {
            if(tempFile.exists()) {
                tempFile.delete()
                logger.debug("\n\t[DEBUG] [video_processing] Temporary file deleted")
            }
        }

        return frames
    }
}