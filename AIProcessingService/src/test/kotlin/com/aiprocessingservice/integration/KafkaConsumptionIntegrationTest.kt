package com.aiprocessingservice.integration

import com.aiprocessingservice.dtos.FileUploadedEventDTO
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.kafka.core.DefaultKafkaConsumerFactory
import org.springframework.kafka.core.DefaultKafkaProducerFactory
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.ContainerProperties
import org.springframework.kafka.listener.KafkaMessageListenerContainer
import org.springframework.kafka.listener.MessageListener
import org.springframework.kafka.support.serializer.JsonDeserializer
import org.springframework.kafka.support.serializer.JsonSerializer
import org.springframework.kafka.test.EmbeddedKafkaBroker
import org.springframework.kafka.test.condition.EmbeddedKafkaCondition
import org.springframework.kafka.test.context.EmbeddedKafka
import org.springframework.kafka.test.utils.ContainerTestUtils
import org.springframework.kafka.test.utils.KafkaTestUtils
import java.util.UUID
import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@EmbeddedKafka(
    partitions = 1,
    topics = ["file-upload.completed"],
    brokerProperties = ["listeners=PLAINTEXT://localhost:0", "port=0"]
)
class KafkaConsumptionIntegrationTest {

    private val embeddedKafkaBroker: EmbeddedKafkaBroker
        get() = EmbeddedKafkaCondition.getBroker()

    private lateinit var kafkaTemplate: KafkaTemplate<String, FileUploadedEventDTO>
    private lateinit var records: BlockingQueue<ConsumerRecord<String, FileUploadedEventDTO>>
    private lateinit var container: KafkaMessageListenerContainer<String, FileUploadedEventDTO>

    @BeforeEach
    fun setup() {
        val producerProps = KafkaTestUtils.producerProps(embeddedKafkaBroker)
        producerProps[ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG] = StringSerializer::class.java
        producerProps[ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG] = JsonSerializer::class.java

        val producerFactory = DefaultKafkaProducerFactory<String, FileUploadedEventDTO>(producerProps)
        kafkaTemplate = KafkaTemplate(producerFactory)
        kafkaTemplate.defaultTopic = "file-upload.completed"

        val consumerProps = KafkaTestUtils.consumerProps("test-group-${UUID.randomUUID()}", "true", embeddedKafkaBroker)
        consumerProps[ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG] = StringDeserializer::class.java
        consumerProps[ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG] = JsonDeserializer::class.java
        consumerProps[JsonDeserializer.TRUSTED_PACKAGES] = "*"
        consumerProps[JsonDeserializer.VALUE_DEFAULT_TYPE] = FileUploadedEventDTO::class.java.name
        consumerProps[ConsumerConfig.AUTO_OFFSET_RESET_CONFIG] = "latest"

        val consumerFactory = DefaultKafkaConsumerFactory<String, FileUploadedEventDTO>(consumerProps)

        val containerProperties = ContainerProperties("file-upload.completed")
        records = LinkedBlockingQueue()
        containerProperties.messageListener = MessageListener<String, FileUploadedEventDTO> { record ->
            records.add(record)
        }

        container = KafkaMessageListenerContainer(consumerFactory, containerProperties)
        container.start()
        ContainerTestUtils.waitForAssignment(container, embeddedKafkaBroker.partitionsPerTopic)
    }

    @AfterEach
    fun tearDown() {
        if (::container.isInitialized) {
            container.stop()
        }
    }

    @Test
    fun `should produce and consume file upload event`() {
        val event = FileUploadedEventDTO(
            fileVersionId = UUID.randomUUID(),
            fileId = UUID.randomUUID(),
            ownerUserId = UUID.randomUUID(),
            filename = "test-file.txt",
            contentType = "text/plain"
        )

        kafkaTemplate.sendDefault(event)
        kafkaTemplate.flush()

        val received = records.poll(10, TimeUnit.SECONDS)
        assertNotNull(received, "Should receive a message")
        assertEquals(event.fileId, received.value().fileId)
        assertEquals(event.filename, received.value().filename)
        assertEquals(event.contentType, received.value().contentType)
    }

    @Test
    fun `should correctly serialize and deserialize FileUploadedEventDTO`() {
        val event = FileUploadedEventDTO(
            fileVersionId = UUID.fromString("11111111-1111-1111-1111-111111111111"),
            fileId = UUID.fromString("22222222-2222-2222-2222-222222222222"),
            ownerUserId = UUID.fromString("33333333-3333-3333-3333-333333333333"),
            filename = "important-document.pdf",
            contentType = "application/pdf"
        )

        kafkaTemplate.sendDefault(event)
        kafkaTemplate.flush()

        val received = records.poll(10, TimeUnit.SECONDS)
        assertNotNull(received)
        assertEquals(UUID.fromString("11111111-1111-1111-1111-111111111111"), received.value().fileVersionId)
        assertEquals(UUID.fromString("22222222-2222-2222-2222-222222222222"), received.value().fileId)
        assertEquals(UUID.fromString("33333333-3333-3333-3333-333333333333"), received.value().ownerUserId)
        assertEquals("important-document.pdf", received.value().filename)
        assertEquals("application/pdf", received.value().contentType)
    }

    @Test
    fun `should handle multiple messages in sequence`() {
        val events = listOf(
            FileUploadedEventDTO(
                fileVersionId = UUID.randomUUID(),
                fileId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                filename = "file1.txt",
                contentType = "text/plain"
            ),
            FileUploadedEventDTO(
                fileVersionId = UUID.randomUUID(),
                fileId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                filename = "file2.json",
                contentType = "application/json"
            ),
            FileUploadedEventDTO(
                fileVersionId = UUID.randomUUID(),
                fileId = UUID.randomUUID(),
                ownerUserId = UUID.randomUUID(),
                filename = "file3.md",
                contentType = "text/markdown"
            )
        )

        events.forEach { event ->
            kafkaTemplate.sendDefault(event)
        }
        kafkaTemplate.flush()

        val receivedEvents = mutableListOf<FileUploadedEventDTO>()
        repeat(3) {
            val received = records.poll(10, TimeUnit.SECONDS)
            assertNotNull(received)
            receivedEvents.add(received.value())
        }

        assertEquals(3, receivedEvents.size)
        assertTrue(receivedEvents.any { it.filename == "file1.txt" })
        assertTrue(receivedEvents.any { it.filename == "file2.json" })
        assertTrue(receivedEvents.any { it.filename == "file3.md" })
    }
}