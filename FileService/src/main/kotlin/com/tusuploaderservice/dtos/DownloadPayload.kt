package com.tusuploaderservice.dtos

import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.core.io.InputStreamResource
import org.springframework.http.MediaType

@Schema(description = "Payload returned when downloading a file")
data class DownloadPayload(
    @field:Schema(hidden = true, description = "Binary resource stream (not serialized in OpenAPI)")
    val resource: InputStreamResource,

    @field:Schema(description = "MIME type of the resource", example = "application/pdf")
    val contentType: MediaType,

    @field:Schema(description = "Content length in bytes", example = "12345")
    val contentLength: Long? = null,

    @field:Schema(description = "Original filename", example = "report.pdf")
    val filename: String
)
