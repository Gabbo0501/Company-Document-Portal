package com.tusuploaderservice.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration

@Configuration
@ConfigurationProperties(prefix = "tus")
class TusProperties {
    lateinit var supportedVersion: String // main version
    lateinit var supportedVersions: List<String> //list of all the supported versions
    lateinit var extensions: String
    var maxSize: Long = 0
    lateinit var storageBaseDir: String
    var uploadTtlDays: Long = 7
    var cleanupIntervalMinutes: Long = 30
    var chunkSize: Long = 5 * 1024 * 1024L //5MB
}
