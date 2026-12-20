package dev.hermeskotlin.ui.knowledge

import androidx.compose.runtime.mutableStateMapOf
import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.knowledge.KnowledgeApi
import dev.hermeskotlin.core.network.ApiResult
import dev.hermeskotlin.designsystem.components.MarkdownPicture
import dev.hermeskotlin.ui.chat.decodeImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The note pictures `![alt](kn-asset:<id>)` name: the id in [link], or null for any other link. */
internal fun assetIdOf(link: String): String? =
    link.takeIf { it.startsWith(ASSET_SCHEME, ignoreCase = true) }?.substring(ASSET_SCHEME.length)?.trim()?.takeIf { it.isNotEmpty() }

private const val ASSET_SCHEME = "kn-asset:"

/** The longest edge a note picture is decoded to; larger ones are scaled down. */
private const val PICTURE_EDGE = 1600

/**
 * The pictures of one gateway's notes, fetched through its signed-in client and decoded once: the renderer asks
 * for a picture from more than one place. Nothing here is a URL, so no token ever travels in one.
 */
internal class KnowledgePictures(
    private val api: KnowledgeApi,
    private val gateway: GatewayUrl,
    private val scope: CoroutineScope,
) {
    private val entries = mutableStateMapOf<String, MarkdownPicture>()

    operator fun get(id: String): MarkdownPicture = entries[id] ?: MarkdownPicture.Loading

    /** Starts fetching [id] unless it is on its way or here already. */
    fun load(id: String) {
        if (id in entries) return
        entries[id] = MarkdownPicture.Loading
        scope.launch {
            val bitmap = when (val result = api.asset(gateway, id)) {
                is ApiResult.Success -> withContext(Dispatchers.Default) { runCatching { decodeImageBitmap(result.value.bytes, PICTURE_EDGE) }.getOrNull() }
                else -> null
            }
            entries[id] = bitmap?.let { MarkdownPicture.Ready(it) } ?: MarkdownPicture.Failed
        }
    }
}
