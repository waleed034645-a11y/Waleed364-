package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.domain.model.AspectRatioOption
import com.example.domain.model.DiscoveredVideoModelsInfo
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

private const val TAG = "VideoBackendClient"
private const val REGION = "us-central1"
private const val UNAVAILABLE_PREFIX = "Free video generation is currently unavailable"

data class StartedVideoJobResult(
    val jobId: String,
    val operationName: String,
    val model: String
)

data class PolledVideoJobResult(
    val done: Boolean,
    val status: String,
    val operationName: String,
    val mimeType: String? = null,
    val error: String? = null
)

class VideoBackendClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun functionUrl(name: String): String {
        val projectId = runCatching { FirebaseApp.getInstance().options.projectId }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: error("Firebase projectId is not configured.")
        return "https://$REGION-$projectId.cloudfunctions.net/$name"
    }

    private suspend fun getAppCheckTokenOrNull(): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            FirebaseAppCheck.getInstance().getAppCheckToken(false)
                .addOnSuccessListener { tokenResult ->
                    if (cont.isActive) cont.resume(tokenResult.token)
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Unable to obtain App Check token", e)
                    if (cont.isActive) cont.resume(null)
                }
        }.onFailure { e ->
            Log.w(TAG, "App Check instance unavailable", e)
            if (cont.isActive) cont.resume(null)
        }
    }

    suspend fun discoverVideoModels(): DiscoveredVideoModelsInfo = withContext(Dispatchers.IO) {
        val token = getAppCheckTokenOrNull()
        if (token.isNullOrBlank()) {
            return@withContext DiscoveredVideoModelsInfo(
                freeEligible = false,
                billingRequired = false,
                statusMessage = "$UNAVAILABLE_PREFIX. Firebase App Check token unavailable."
            )
        }

        val url = runCatching { functionUrl("discoverVideoModels") }.getOrElse {
            return@withContext DiscoveredVideoModelsInfo(
                freeEligible = false,
                statusMessage = "$UNAVAILABLE_PREFIX. ${it.localizedMessage ?: "Firebase not configured."}"
            )
        }

        val payload = JSONObject().put("data", JSONObject()).toString()
        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("X-Firebase-AppCheck", token)
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val backendMsg = parseErrorMessage(rawBody, resp.code)
                    val userMsg = if (resp.code == 404) {
                        "$UNAVAILABLE_PREFIX. Video backend service is not deployed yet (HTTP 404)."
                    } else if (backendMsg.contains(UNAVAILABLE_PREFIX, ignoreCase = true)) {
                        backendMsg
                    } else {
                        "$UNAVAILABLE_PREFIX ($backendMsg)."
                    }
                    return@use DiscoveredVideoModelsInfo(
                        freeEligible = false,
                        billingRequired = resp.code == 412,
                        statusMessage = userMsg
                    )
                }

                val root = JSONObject(rawBody)
                val result = root.optJSONObject("result") ?: root
                val freeEligible = result.optBoolean("freeEligible", false)
                val billingRequired = result.optBoolean("billingRequired", false)
                val recommendedModel = result.optString("recommendedModel", "").ifBlank { null }
                val modelsArr = result.optJSONArray("discoveredModels") ?: JSONArray()
                val names = (0 until modelsArr.length()).mapNotNull { idx ->
                    modelsArr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                }
                val statusMsg = result.optString("statusMessage", "").ifBlank {
                    if (freeEligible) "Eligible video model ready: ${recommendedModel ?: "Available"}"
                    else "$UNAVAILABLE_PREFIX."
                }
                DiscoveredVideoModelsInfo(
                    freeEligible = freeEligible,
                    billingRequired = billingRequired,
                    recommendedModel = recommendedModel,
                    discoveredModelNames = names,
                    statusMessage = statusMsg
                )
            }
        }.getOrElse { err ->
            Log.w(TAG, "Video model discovery request failed", err)
            DiscoveredVideoModelsInfo(
                freeEligible = false,
                statusMessage = "$UNAVAILABLE_PREFIX. Network error: ${err.localizedMessage ?: "unreachable"}"
            )
        }
    }

    suspend fun startVideoGenerationJob(
        projectId: String,
        sceneIndex: Int,
        prompt: String,
        aspectRatio: AspectRatioOption,
        durationSeconds: Int,
        model: String? = null,
        imageBase64: String? = null,
        referenceImagesBase64: List<String> = emptyList()
    ): Result<StartedVideoJobResult> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAppCheckTokenOrNull()
                ?: error("$UNAVAILABLE_PREFIX. Firebase App Check token unavailable.")
            val url = functionUrl("startVideoGenerationJob")

            val data = JSONObject().apply {
                put("projectId", projectId)
                put("sceneIndex", sceneIndex)
                put("prompt", prompt.take(2400))
                put("aspectRatio", aspectRatio.code)
                put("durationSeconds", durationSeconds.coerceIn(4, 10))
                if (!model.isNullOrBlank()) put("model", model)
                if (!imageBase64.isNullOrBlank()) put("imageBase64", imageBase64)
                if (referenceImagesBase64.isNotEmpty()) {
                    put("referenceImagesBase64", JSONArray(referenceImagesBase64.take(3)))
                }
            }
            val body = JSONObject().put("data", data).toString()
            val req = Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("X-Firebase-AppCheck", token)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(parseErrorMessage(raw, resp.code))
                }
                val result = JSONObject(raw).let { it.optJSONObject("result") ?: it }
                val opName = result.optString("operationName", "")
                require(opName.isNotBlank()) { "Backend did not return a video operationName." }
                StartedVideoJobResult(
                    jobId = result.optString("jobId", ""),
                    operationName = opName,
                    model = result.optString("model", model ?: "")
                )
            }
        }
    }

    suspend fun pollVideoGenerationJob(
        operationName: String,
        jobId: String? = null
    ): Result<PolledVideoJobResult> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAppCheckTokenOrNull()
                ?: error("Firebase App Check token unavailable while polling.")
            val url = functionUrl("pollVideoGenerationJob")
            val data = JSONObject().apply {
                put("operationName", operationName)
                if (!jobId.isNullOrBlank()) put("jobId", jobId)
            }
            val body = JSONObject().put("data", data).toString()
            val req = Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("X-Firebase-AppCheck", token)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(parseErrorMessage(raw, resp.code))
                }
                val result = JSONObject(raw).let { it.optJSONObject("result") ?: it }
                PolledVideoJobResult(
                    done = result.optBoolean("done", false),
                    status = result.optString("status", "RUNNING"),
                    operationName = result.optString("operationName", operationName),
                    mimeType = result.optString("mimeType", "").ifBlank { null },
                    error = result.optString("error", "").ifBlank { null }
                )
            }
        }
    }

    suspend fun downloadVideoAsset(
        operationName: String,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getAppCheckTokenOrNull()
                ?: error("Firebase App Check token unavailable while downloading MP4.")
            val encodedOp = URLEncoder.encode(operationName, "UTF-8")
            val url = "${functionUrl("downloadVideoAsset")}?operationName=$encodedOp"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("X-Firebase-AppCheck", token)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    error(parseErrorMessage(errText, resp.code))
                }
                val body = resp.body ?: error("Empty MP4 download response.")
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { out ->
                    body.byteStream().use { input ->
                        input.copyTo(out)
                    }
                }
                require(destFile.exists() && destFile.length() > 0L) {
                    "Downloaded video clip was empty."
                }
                destFile
            }
        }
    }

    fun encodeImageFileToBase64(file: File): String? = runCatching {
        if (!file.exists() || file.length() <= 0L) return null
        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
    }.getOrNull()

    private fun parseErrorMessage(rawBody: String, httpCode: Int): String {
        val parsed = runCatching {
            val obj = JSONObject(rawBody)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("error").takeIf { it.isNotBlank() }
        }.getOrNull()
        return parsed ?: "HTTP $httpCode error from video backend."
    }
}
