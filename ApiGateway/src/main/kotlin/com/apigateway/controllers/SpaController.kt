package com.apigateway.controllers

import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource
import org.springframework.core.io.Resource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.MediaTypeFactory
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import java.net.URI

@Controller
class SpaController {

    private val log = LoggerFactory.getLogger(SpaController::class.java)

    @GetMapping("/")
    fun rootRedirect(): ResponseEntity<Void> {
        log.info("[spa] redirecting '/' to /ui/")
        return ResponseEntity.status(302).location(URI.create("/ui/")).build()
    }

    @GetMapping("/index.html")
    fun indexRedirect(): ResponseEntity<Void> {
        log.info("[spa] redirecting '/index.html' to /ui/")
        return ResponseEntity.status(302).location(URI.create("/ui/")).build()
    }

    @GetMapping("/ui", "/ui/")
    fun uiRoot(): ResponseEntity<Resource> {
        val index = ClassPathResource("static/ui/index.html")
        if (!index.exists()) {
            log.error("[spa] index.html not found at classpath 'static/ui/index.html'. Check that files were copied to resources/static/ui/")
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null)
        }
        log.info("[spa] direct serve index.html for /ui/")
        return ResponseEntity.ok()
            .contentType(MediaType.TEXT_HTML)
            .body(index)
    }

    @GetMapping("/ui/**")
    fun uiFallback(request: HttpServletRequest): ResponseEntity<Resource> {
        val path = request.requestURI
        val resourcePath = "static${if (path.startsWith('/')) path else "/$path"}"
            .removePrefix("/")

        val lastSegment = path.substringAfterLast('/')
        val looksLikeFile = lastSegment.contains('.')

        log.info("[spa] request received path='{}' resourcePath='{}' looksLikeFile={}", path, resourcePath, looksLikeFile)

        if (looksLikeFile) {
            val asset = ClassPathResource(resourcePath)
            if (asset.exists()) {
                val mediaType = MediaTypeFactory.getMediaType(asset)
                    .orElse(MediaType.APPLICATION_OCTET_STREAM)

                log.info("[spa] serving asset '{}', contentType={}", resourcePath, mediaType)

                return ResponseEntity.ok()
                    .contentType(mediaType)
                    .body(asset)
            } else {
                log.warn("[spa] asset not found: '{}' (requested path='{}')", resourcePath, path)
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null)
            }
        }

        val index = ClassPathResource("static/ui/index.html")
        if (!index.exists()) {
            log.error("[spa] index.html not found (fallback). Check resources/static/ui/")
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(null)
        }
        log.info("[spa] serving SPA index.html for path='{}'", path)
        return ResponseEntity.ok()
            .contentType(MediaType.TEXT_HTML)
            .body(index)
    }
}
