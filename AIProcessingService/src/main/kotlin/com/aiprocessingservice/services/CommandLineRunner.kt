package com.aiprocessingservice.services

import org.springframework.ai.chat.client.ChatClient
import org.springframework.boot.CommandLineRunner
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

@Component
@Profile("ai-test")
class AiConnectivityTest(private val chatClient: ChatClient) : CommandLineRunner {

    override fun run(vararg args: String?) {
        try {
            println("--- AI CONNECTIVITY TEST STARTED ---")
            val answer = chatClient.prompt()
                .user("Reply with only the word 'WORKING' if you can read this.")
                .call()
                .content()

            println("--- AI RESPONSE: $answer ---")
        } catch (e: Exception) {
            println("--- AI CONNECTION ERROR: ${e.message} ---")
            e.printStackTrace()
        }
    }
}