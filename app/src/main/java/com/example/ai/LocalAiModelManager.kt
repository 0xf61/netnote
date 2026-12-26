package com.example.ai

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

enum class LocalAiModelFormat {
    BUILTIN
}

data class LocalAiModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val quantization: String,
    val expectedSizeMb: Int = 0,
    val isBuiltIn: Boolean = true,
    val format: LocalAiModelFormat = LocalAiModelFormat.BUILTIN
)

enum class ModelDownloadStatus {
    DOWNLOADED
}

data class LocalAiModelRuntime(
    val spec: LocalAiModelSpec,
    val status: ModelDownloadStatus = ModelDownloadStatus.DOWNLOADED,
    val progress: Float = 1f
)

/**
 * Provides metadata for NetNot's built-in lightweight offline engine (`NetNot Local AI v2` —
 * ML Kit OCR + Image Labeling + TR/EN [StructuredAiPipeline]).
 *
 * Also cleans up any legacy downloaded `.task` / `.gguf` files from `filesDir/ai_models/` so
 * users upgrading from older builds automatically reclaim storage space.
 */
class LocalAiModelManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val BUILTIN_MODEL_ID = "builtin-heuristic"

        val builtinSpec = LocalAiModelSpec(
            id = BUILTIN_MODEL_ID,
            name = "NetNot Local AI v2",
            subtitle = "Fast built-in TR/EN task, card & document extraction + ML Kit OCR",
            quantization = "ON-DEVICE",
            expectedSizeMb = 0,
            isBuiltIn = true,
            format = LocalAiModelFormat.BUILTIN
        )

        val catalog: List<LocalAiModelSpec> = listOf(builtinSpec)

        fun getModelsDir(context: Context): File = File(context.filesDir, "ai_models")

        fun clearLegacyDownloadedModels(context: Context): Int {
            val dir = getModelsDir(context)
            if (!dir.exists()) return 0
            var deleted = 0
            runCatching {
                dir.listFiles()?.forEach { file ->
                    if (file.deleteRecursively()) deleted++
                }
                dir.delete()
            }
            return deleted
        }
    }

    private val _models = MutableStateFlow(
        catalog.map { LocalAiModelRuntime(spec = it, status = ModelDownloadStatus.DOWNLOADED, progress = 1f) }
    )
    val models: StateFlow<List<LocalAiModelRuntime>> = _models.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            clearLegacyDownloadedModels(context)
        }
    }

    fun isModelDownloaded(modelId: String): Boolean = modelId == BUILTIN_MODEL_ID

    fun clearLegacyModelsAsync() {
        scope.launch(Dispatchers.IO) {
            clearLegacyDownloadedModels(context)
        }
    }
}
