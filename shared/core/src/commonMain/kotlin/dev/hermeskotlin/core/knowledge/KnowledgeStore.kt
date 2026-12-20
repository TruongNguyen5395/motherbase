package dev.hermeskotlin.core.knowledge

import dev.hermeskotlin.core.gateway.GatewayUrl
import dev.hermeskotlin.core.network.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Whether a gateway has the Knowledge plugin. */
enum class KnowledgeAvailability { Unknown, Present, Missing }

/** A request, from anywhere in the app, to open one note in the Knowledge page. */
data class KnowledgeJump(val gateway: GatewayUrl, val slug: String, val requestSeq: Long = 0L)

/**
 * What the app shares about Knowledge outside its page: which gateways have the plugin (the sidebar shows the
 * page, and a chat the "based on knowledge" switch, only where it is), and a pending request to open a note.
 * Held per gateway: another gateway's answer never says anything about this one.
 */
class KnowledgeStore(private val api: KnowledgeApi) {

    private val _availability = MutableStateFlow<Map<GatewayUrl, KnowledgeAvailability>>(emptyMap())
    val availability: StateFlow<Map<GatewayUrl, KnowledgeAvailability>> = _availability.asStateFlow()

    private val _pendingOpen = MutableStateFlow<KnowledgeJump?>(null)

    /** The note some other screen asked to open; the sidebar takes it with [consume] once it has opened the page. */
    val pendingOpen: StateFlow<KnowledgeJump?> = _pendingOpen.asStateFlow()

    fun availabilityOf(gateway: GatewayUrl): KnowledgeAvailability = _availability.value[gateway] ?: KnowledgeAvailability.Unknown

    /**
     * Asks the gateway for its Knowledge health and remembers whether the plugin is there. A gateway that can't
     * be reached stays as it was: that says nothing about the plugin.
     */
    suspend fun check(gateway: GatewayUrl): KnowledgeAvailability {
        val found = when (val result = api.health(gateway)) {
            is ApiResult.Success -> KnowledgeAvailability.Present
            else -> if (result.isMissing) KnowledgeAvailability.Missing else return availabilityOf(gateway)
        }
        _availability.update { it + (gateway to found) }
        return found
    }

    /** Opens [slug] in the Knowledge page of [gateway]: for a wikilink, a citation or a search hit elsewhere in the app. */
    fun requestOpen(gateway: GatewayUrl, slug: String) {
        _pendingOpen.update { KnowledgeJump(gateway, slug, (it?.requestSeq ?: 0L) + 1L) }
    }

    /** Clears [expected] once it was handled, without dropping a newer request. */
    fun consume(expected: KnowledgeJump) {
        _pendingOpen.compareAndSet(expected, null)
    }
}
