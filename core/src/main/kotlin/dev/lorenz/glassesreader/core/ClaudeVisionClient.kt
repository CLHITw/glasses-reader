package dev.lorenz.glassesreader.core

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.RateLimitException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaImageBlockParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.util.Base64

/**
 * [VisionClient] backed by the Claude Messages API (official Anthropic Java SDK).
 *
 * The API key is passed in at runtime (entered in the app's settings); it is never compiled in.
 */
class ClaudeVisionClient(
    apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val effort: BetaOutputConfig.Effort = BetaOutputConfig.Effort.LOW,
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        .timeout(Duration.ofSeconds(60))
        .build(),
) : VisionClient {

    fun buildParams(jpeg: ByteArray, request: AskRequest): MessageCreateParams {
        val image = BetaImageBlockParam.builder()
            .source(
                BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG)
                    .data(Base64.getEncoder().encodeToString(jpeg))
                    .build()
            )
            .build()
        val text = BetaTextBlockParam.builder().text(Prompts.user(request.mode, request.question)).build()

        val builder = MessageCreateParams.builder()
            .model(model)
            .maxTokens(2048L)
            .system(Prompts.system(request.answerLanguage))
            .outputConfig(BetaOutputConfig.builder().effort(effort).build())
            .addUserMessageOfContentBlockParams(
                listOf(BetaContentBlockParam.ofImage(image), BetaContentBlockParam.ofText(text))
            )
        if (supportsServerFallback(model)) {
            // If a safety classifier declines the request, let the API retry on a fallback model
            // instead of returning nothing.
            builder.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        }
        return builder.build()
    }

    override suspend fun ask(jpeg: ByteArray, request: AskRequest): String = withContext(Dispatchers.IO) {
        val params = buildParams(jpeg, request)
        val response = try {
            client.beta().messages().create(params)
        } catch (e: UnauthorizedException) {
            throw VisionException("API key 无效", e)
        } catch (e: RateLimitException) {
            throw VisionException("请求太频繁，稍后再试", e)
        } catch (e: OverloadedException) {
            throw VisionException("Claude 繁忙，稍后再试", e)
        } catch (e: AnthropicServiceException) {
            throw VisionException("Claude 出错 (${e.statusCode()})", e)
        } catch (e: Exception) {
            throw VisionException("网络错误：${e.message ?: e.javaClass.simpleName}", e)
        }
        if (response.stopReason().orElse(null) == BetaStopReason.REFUSAL) {
            throw VisionException("Claude 拒绝回答这张图")
        }
        val answer = response.content()
            .mapNotNull { block -> block.text().orElse(null)?.text() }
            .joinToString("")
            .trim()
        if (answer.isEmpty()) throw VisionException("Claude 没有返回文字")
        answer
    }

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"

        /** Models offered in the app's settings. */
        val MODELS = listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5")

        /** Server-side refusal fallbacks exist for the Opus 5.5 / Sonnet 5.5 / Fable line, not Haiku. */
        fun supportsServerFallback(model: String): Boolean =
            model.startsWith("claude-opus-5") || model.startsWith("claude-sonnet-5-5") ||
                model.startsWith("claude-fable-5")
    }
}
