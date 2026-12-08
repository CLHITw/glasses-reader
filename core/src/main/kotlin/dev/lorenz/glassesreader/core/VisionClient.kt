package dev.lorenz.glassesreader.core

/** Sends a photo (and optionally a question) to a vision model and returns a short answer. */
fun interface VisionClient {
    suspend fun ask(jpeg: ByteArray, request: AskRequest): String
}

data class AskRequest(
    val mode: ReadMode = ReadMode.EXPLAIN,
    val question: String? = null,
    val answerLanguage: String = "Chinese (简体中文)",
)

class VisionException(message: String, cause: Throwable? = null) : Exception(message, cause)
