package dev.hermeskotlin.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Code
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.Network
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.designsystem.background
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code as codeTypography
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.CodeArtifact
import dev.hermeskotlin.designsystem.components.CopyButton
import dev.hermeskotlin.designsystem.components.LocalCodeWrap
import dev.hermeskotlin.designsystem.components.LocalInlineCodeBlockRenderer
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusLarge
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.surface3
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.designsystem.well
import dev.hermeskotlin.ui.PlatformBackHandler
import dev.hermeskotlin.ui.chat.WidgetWebView
import dev.hermeskotlin.ui.chat.loadMermaidJs
import dev.hermeskotlin.ui.chat.mermaidDocument
import dev.hermeskotlin.ui.chat.mermaidReportedHeight
import dev.hermeskotlin.ui.chat.rememberWidgetTheme
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.common_back
import dev.hermeskotlin.ui.resources.knowledge_mermaid_code
import dev.hermeskotlin.ui.resources.knowledge_mermaid_expand
import dev.hermeskotlin.ui.resources.knowledge_mermaid_preview
import org.jetbrains.compose.resources.stringResource

/**
 * Provides [LocalInlineCodeBlockRenderer] so any ```mermaid fenced block inside [MarkdownText] renders directly
 * in visual diagram preview mode by default, with controls to toggle raw source, copy, or expand full screen.
 */
@Composable
internal fun ProvideInlineMermaid(content: @Composable () -> Unit) {
    var expandedDiagram by remember { mutableStateOf<String?>(null) }
    val renderer: @Composable (CodeArtifact, @Composable () -> Unit) -> Unit = remember {
        { artifact, rawCodeBlock ->
            if (artifact.language == "mermaid") {
                InlineMermaidCard(
                    diagram = artifact.content,
                    rawCodeBlock = rawCodeBlock,
                    onExpand = { expandedDiagram = artifact.content },
                )
            } else {
                rawCodeBlock()
            }
        }
    }
    CompositionLocalProvider(LocalInlineCodeBlockRenderer provides renderer) {
        Box(Modifier.fillMaxSize()) {
            content()
            val full = expandedDiagram
            if (full != null) {
                ExpandedMermaidOverlay(
                    diagram = full,
                    onDismiss = { expandedDiagram = null },
                )
            }
        }
    }
}

private const val MIN_MERMAID_CARD_HEIGHT = 150
private const val MAX_MERMAID_CARD_HEIGHT = 520

internal fun estimateMermaidHeight(diagram: String): Dp {
    val lines = diagram.lineSequence().count { it.isNotBlank() }
    return (160 + lines * 12).coerceIn(200, 340).dp
}

@Composable
private fun InlineMermaidCard(
    diagram: String,
    rawCodeBlock: @Composable () -> Unit,
    onExpand: () -> Unit,
) {
    var showPreview by rememberSaveable(diagram.hashCode()) { mutableStateOf(true) }
    var webFailure by remember(diagram) { mutableStateOf<String?>(null) }
    var measuredHeight by remember(diagram) { mutableStateOf<Dp?>(null) }
    if (webFailure != null) {
        // Runtime lacks an isolated WebView (e.g. headless/unsupported desktop): degrade cleanly to standard code block.
        rawCodeBlock()
        return
    }
    val mermaidJs by produceState<String?>(null) {
        value = runCatching { loadMermaidJs() }.getOrNull()
    }
    val theme = rememberWidgetTheme()
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val wrap = LocalCodeWrap.current
    val diagramWord = stringResource(Res.string.knowledge_mermaid_preview)
    val codeWord = stringResource(Res.string.knowledge_mermaid_code)
    val expandWord = stringResource(Res.string.knowledge_mermaid_expand)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(shape)
                .background(Theme[colors][well])
                .border(1.dp, Theme[colors][stroke], shape),
        ) {
            DisableSelection {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Theme[colors][surface2])
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UnstyledIcon(
                        Lucide.Network,
                        contentDescription = null,
                        tint = Theme[colors][textTertiary],
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        "mermaid",
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        modifier = Modifier.weight(1f),
                    )
                    MermaidHeaderPill(
                        icon = if (showPreview) Lucide.Code else Lucide.Eye,
                        label = if (showPreview) codeWord else diagramWord,
                        onClick = { showPreview = !showPreview },
                    )
                    if (showPreview) {
                        MermaidHeaderPill(
                            icon = Lucide.Maximize,
                            label = expandWord,
                            iconOnly = true,
                            onClick = onExpand,
                        )
                    }
                    CopyButton(diagram)
                }
            }
            if (showPreview) {
                val js = mermaidJs
                val height = measuredHeight ?: remember(diagram) { estimateMermaidHeight(diagram) }
                if (js == null) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        Spinner()
                    }
                } else {
                    val doc = remember(diagram, theme, js) { mermaidDocument(diagram, theme, js, inline = true) }
                    WidgetWebView(
                        html = doc,
                        theme = theme,
                        name = diagramWord,
                        modifier = Modifier.fillMaxWidth().height(height),
                        onFailure = { webFailure = it },
                        prewrapped = true,
                        keepWheel = false,
                        onTitle = { title ->
                            mermaidReportedHeight(title)?.let { cssPx ->
                                measuredHeight = cssPx.coerceIn(MIN_MERMAID_CARD_HEIGHT, MAX_MERMAID_CARD_HEIGHT).dp
                            }
                        },
                    )
                }
            } else {
                val scroll = rememberScrollState()
                val sideways = if (wrap) Modifier else Modifier.horizontalScroll(scroll)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .then(sideways)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicText(
                        diagram,
                        style = Theme[typography][codeTypography].copy(
                            color = Theme[colors][textColor],
                            textDirection = TextDirection.Ltr,
                        ),
                        softWrap = wrap,
                    )
                }
            }
        }
    }
}

@Composable
private fun MermaidHeaderPill(
    icon: ImageVector,
    label: String,
    iconOnly: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 28.dp)
            .clip(CircleShape)
            .background(Theme[colors][surface3], CircleShape)
            .handCursor()
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = if (iconOnly) 8.dp else 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnstyledIcon(icon, contentDescription = if (iconOnly) label else null, tint = Theme[colors][textSecondary], modifier = Modifier.size(12.dp))
        if (!iconOnly) {
            Text(label, style = Theme[typography][caption], color = Theme[colors][textSecondary], maxLines = 1)
        }
    }
}

@Composable
private fun ExpandedMermaidOverlay(
    diagram: String,
    onDismiss: () -> Unit,
) {
    PlatformBackHandler(enabled = true) { onDismiss() }
    val mermaidJs by produceState<String?>(null) {
        value = runCatching { loadMermaidJs() }.getOrNull()
    }
    val theme = rememberWidgetTheme()
    val shape = RoundedCornerShape(Theme[radii][radiusLarge])
    Box(
        Modifier
            .fillMaxSize()
            .background(Theme[colors][background].copy(alpha = 0.94f))
            .padding(16.dp),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Theme[colors][surface], shape)
                .border(1.dp, Theme[colors][stroke], shape),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Theme[colors][surface2])
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UnstyledIcon(Lucide.Network, contentDescription = null, tint = Theme[colors][textSecondary], modifier = Modifier.size(15.dp))
                Text(
                    stringResource(Res.string.knowledge_mermaid_preview),
                    style = Theme[typography][caption],
                    color = Theme[colors][textColor],
                    modifier = Modifier.weight(1f),
                )
                CopyButton(diagram)
                IconButton(
                    Lucide.X,
                    contentDescription = stringResource(Res.string.common_back),
                    onClick = onDismiss,
                )
            }
            val js = mermaidJs
            if (js == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
            } else {
                val doc = remember(diagram, theme, js) { mermaidDocument(diagram, theme, js) }
                WidgetWebView(
                    html = doc,
                    theme = theme,
                    name = stringResource(Res.string.knowledge_mermaid_preview),
                    modifier = Modifier.fillMaxSize(),
                    onFailure = { onDismiss() },
                    prewrapped = true,
                    keepWheel = true,
                )
            }
        }
    }
}
