package com.aiprocessingservice.services
import com.aiprocessingservice.dtos.RagQueryRequest
import com.aiprocessingservice.dtos.RagQueryResponse
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DtoSerializationTest {

    private val mapper = jacksonObjectMapper()

    @Test
    fun `should serialize and deserialize RagQueryRequest`() {

        val dto = RagQueryRequest(
            question = "hello",
            userId = "u1",
            topK = 5,
        )

        val json = mapper.writeValueAsString(dto)

        val restored = mapper.readValue<RagQueryRequest>(json)

        assertEquals(dto, restored)
    }

    @Test
    fun `should serialize and deserialize RagQueryResponse`() {

        val dto = RagQueryResponse(
            answer = "response",
            totalChunksFound = 3,
            sources = emptyList()
        )

        val json = mapper.writeValueAsString(dto)

        val restored = mapper.readValue<RagQueryResponse>(json)

        assertEquals(dto, restored)
    }
}