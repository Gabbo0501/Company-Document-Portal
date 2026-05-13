package com.tusuploaderservice.dtos

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Partial metadata update for a file or upload")
data class MetadataUpdate(
    @field:Schema(description = "New filename (optional)", example = "newname.pdf")
    val filename: String? = null,

    @field:Schema(description = "Free-form metadata string (optional)", example = "{\"author\":\"Mario\"}")
    val metadata: String? = null,
)
