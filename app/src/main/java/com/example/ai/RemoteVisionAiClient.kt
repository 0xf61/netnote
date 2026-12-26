package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.local.RemoteAiConfig
import com.example.data.local.RemoteAiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Remote Vision & RAG AI client supporting:
 * - Ollama (`/api/chat` with `images: [base64]`)
 * - OpenRouter / OpenAI-compatible (`/chat/completions` with `image_url` data URI)
 *
 * Uses standard `HttpURLConnection` on `Dispatchers.IO` with zero extra runtime dependencies.
 * Reuses `LocalVlmRuntime.buildStructuredVisionPrompt` and `LocalVlmRuntime.parseVlmJsonResponse`
 * so remote and on-device vision extractions share one exact schema.
 */
object RemoteVisionAiClient {

    private const val TAG = "RemoteVisionAiClient"
    private const val MAX_IMAGE_SIDE = 1024
    private const val JPEG_QUALITY = 82

    suspend fun analyzeImage(
        config: RemoteAiConfig,
        bitmap: Bitmap,
        ocrText: String,
        userNote: String
    ): VlmVisualExtraction? = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext null

        runCatching {
            val prompt = LocalVlmRuntime.buildStructuredVisionPrompt(
                ocrText = ocrText,
                userNote = userNote
            )
            val b64 = encodeBitmapJpegBase64(bitmap)
            val endpoint = buildChatEndpoint(config)
            val payload = when (config.provider) {
                RemoteAiProvider.OLLAMA -> buildOllamaVisionPayload(config.modelName.trim(), prompt, b64)
                RemoteAiProvider.OPENROUTER,
                RemoteAiProvider.OPENAI_COMPATIBLE -> buildOpenAiVisionPayload(config.modelName.trim(), prompt, b64)
                RemoteAiProvider.NONE -> return@withContext null
            }

            val rawBody = postJson(
                urlString = endpoint,
                bodyJson = payload.toString(),
                apiKey = config.apiKey,
                isOpenRouter = config.provider == RemoteAiProvider.OPENROUTER,
                connectTimeoutMs = 12_000,
                readTimeoutMs = 60_000
            ).getOrNull() ?: return@withContext null

            val assistantText = extractChatText(config.provider, rawBody) ?: return@withContext null
            LocalVlmRuntime.parseVlmJsonResponse(
                raw = assistantText,
                modelName = "${config.provider.labelTr}: ${config.modelName.trim()}"
            )
        }.onFailure { err ->
            Log.w(TAG, "Remote Vision AI analyzeImage failed safely: ${err.message}")
        }.getOrNull()
    }

    suspend fun chatWithRag(
        config: RemoteAiConfig,
        userQuery: String,
        contextText: String
    ): String? = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext null

        runCatching {
            val systemPrompt = buildString {
                appendLine("You are the personal note assistant for the NetNot app.")
                appendLine("Answer briefly, clearly, and helpfully using only the user notes context provided below.")
                appendLine("If the information is not in the notes, say so clearly and do not make things up.")
                appendLine("You may briefly mention the titles of relevant notes.")
                if (contextText.isNotBlank()) {
                    appendLine()
                    appendLine("--- RELEVANT NOTES ---")
                    appendLine(contextText.take(6500))
                }
            }.trim()

            val endpoint = buildChatEndpoint(config)
            val payload = when (config.provider) {
                RemoteAiProvider.OLLAMA -> JSONObject().apply {
                    put("model", config.modelName.trim())
                    put("stream", false)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", userQuery.trim())
                        })
                    })
                }
                RemoteAiProvider.OPENROUTER,
                RemoteAiProvider.OPENAI_COMPATIBLE -> JSONObject().apply {
                    put("model", config.modelName.trim())
                    put("temperature", 0.3)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", userQuery.trim())
                        })
                    })
                }
                RemoteAiProvider.NONE -> return@withContext null
            }

            val rawBody = postJson(
                urlString = endpoint,
                bodyJson = payload.toString(),
                apiKey = config.apiKey,
                isOpenRouter = config.provider == RemoteAiProvider.OPENROUTER,
                connectTimeoutMs = 12_000,
                readTimeoutMs = 45_000
            ).getOrNull() ?: return@withContext null

            extractChatText(config.provider, rawBody)?.trim()?.takeIf { it.isNotBlank() }
        }.onFailure { err ->
            Log.w(TAG, "Remote RAG chat failed safely: ${err.message}")
        }.getOrNull()
    }

    suspend fun testConnection(config: RemoteAiConfig): Result<String> = withContext(Dispatchers.IO) {
        if (config.provider == RemoteAiProvider.NONE) {
            return@withContext Result.failure(IllegalArgumentException("Select a provider first"))
        }
        if (config.baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Base URL cannot be empty"))
        }
        if (config.modelName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Model name cannot be empty"))
        }

        runCatching {
            val endpoint = buildChatEndpoint(config)
            val payload = JSONObject().apply {
                put("model", config.modelName.trim())
                if (config.provider == RemoteAiProvider.OLLAMA) {
                    put("stream", false)
                } else {
                    put("max_tokens", 16)
                    put("temperature", 0.0)
                }
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", "Reply with OK only.")
                    })
                })
            }

            val body = postJson(
                urlString = endpoint,
                bodyJson = payload.toString(),
                apiKey = config.apiKey,
                isOpenRouter = config.provider == RemoteAiProvider.OPENROUTER,
                connectTimeoutMs = 10_000,
                readTimeoutMs = 20_000
            ).getOrThrow()

            val reply = extractChatText(config.provider, body)?.trim().orEmpty()
            if (reply.isNotBlank()) {
                "Connection successful (${config.modelName.trim()})"
            } else {
                "Server responded, but the text was empty"
            }
        }
    }

    private fun buildChatEndpoint(config: RemoteAiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/')
        return when (config.provider) {
            RemoteAiProvider.OLLAMA -> {
                if (base.endsWith("/api/chat")) base else "$base/api/chat"
            }
            RemoteAiProvider.OPENROUTER,
            RemoteAiProvider.OPENAI_COMPATIBLE -> {
                if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
            }
            RemoteAiProvider.NONE -> base
        }
    }

    private fun buildOllamaVisionPayload(model: String, prompt: String, base64Jpeg: String): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("stream", false)
            put("format", "json")
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                    put("images", JSONArray().apply { put(base64Jpeg) })
                })
            })
        }
    }

    private fun buildOpenAiVisionPayload(model: String, prompt: String, base64Jpeg: String): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("temperature", 0.2)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "text")
                            put("text", prompt)
                        })
                        put(JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().apply {
                                put("url", "data:image/jpeg;base64,$base64Jpeg")
                            })
                        })
                    })
                })
            })
        }
    }

    private fun encodeBitmapJpegBase64(source: Bitmap): String {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val maxDim = maxOf(w, h)
        val scaled = if (maxDim > MAX_IMAGE_SIDE) {
            val ratio = MAX_IMAGE_SIDE.toFloat() / maxDim.toFloat()
            val nw = (w * ratio).toInt().coerceAtLeast(1)
            val nh = (h * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, nw, nh, true)
        } else {
            source
        }
        return try {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (scaled !== source) {
                runCatching { scaled.recycle() }
            }
        }
    }

    private fun extractChatText(provider: RemoteAiProvider, responseBody: String): String? {
        return runCatching {
            val root = JSONObject(responseBody)
            when (provider) {
                RemoteAiProvider.OLLAMA -> {
                    root.optJSONObject("message")?.optString("content")?.takeIf { it.isNotBlank() }
                }
                RemoteAiProvider.OPENROUTER,
                RemoteAiProvider.OPENAI_COMPATIBLE -> {
                    val message = root.optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("message") ?: return@runCatching null
                    val rawContent = message.opt("content")
                    when (rawContent) {
                        is String -> rawContent.takeIf { it.isNotBlank() }
                        is JSONArray -> buildString {
                            for (i in 0 until rawContent.length()) {
                                val part = rawContent.optJSONObject(i)
                                if (part != null && part.has("text")) {
                                    append(part.optString("text"))
                                }
                            }
                        }.takeIf { it.isNotBlank() }
                        else -> null
                    }
                }
                RemoteAiProvider.NONE -> null
            }
        }.getOrNull()
    }

    private fun postJson(
        urlString: String,
        bodyJson: String,
        apiKey: String,
        isOpenRouter: Boolean,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                val cleanKey = apiKey.trim()
                if (cleanKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $cleanKey")
                }
                if (isOpenRouter) {
                    setRequestProperty("HTTP-Referer", "https://netnot.local")
                    setRequestProperty("X-Title", "NetNot")
                }
            }

            val bytes = bodyJson.toByteArray(Charsets.UTF_8)
            connection.outputStream.use { os ->
                os.write(bytes)
                os.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code in 200..299) {
                Result.success(text)
            } else {
                val snippet = extractErrorMessage(text) ?: text.take(180)
                Result.failure(IllegalStateException("HTTP $code: $snippet"))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun extractErrorMessage(errorBody: String): String? {
        if (errorBody.isBlank()) return null
        return runCatching {
            val obj = JSONObject(errorBody)
            when {
                obj.has("error") && obj.opt("error") is JSONObject ->
                    obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                obj.has("error") -> obj.optString("error").takeIf { it.isNotBlank() }
                obj.has("message") -> obj.optString("message").takeIf { it.isNotBlank() }
                else -> null
            }
        }.getOrNull()
    }
}
