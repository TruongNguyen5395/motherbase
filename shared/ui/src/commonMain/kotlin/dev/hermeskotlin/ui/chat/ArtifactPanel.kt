package dev.hermeskotlin.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowUp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.CornerUpLeft
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FileImage
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageCircleQuestion
import com.composables.icons.lucide.PanelRight
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.TextInput
import com.composeunstyled.UnstyledIcon
import com.composeunstyled.UnstyledTextField
import com.composeunstyled.theme.Theme
import dev.hermeskotlin.core.chat.AsideItem
import dev.hermeskotlin.core.chat.AttachmentKind
import dev.hermeskotlin.core.chat.ChatArtifacts
import dev.hermeskotlin.core.chat.ChatLinkArtifact
import dev.hermeskotlin.core.chat.LinkSender
import dev.hermeskotlin.core.chat.ModifiedFileArtifact
import dev.hermeskotlin.core.chat.ReferencedFileArtifact
import dev.hermeskotlin.core.chat.UploadArtifact
import dev.hermeskotlin.core.chat.linkFileUris
import dev.hermeskotlin.core.media.GatewayFile
import dev.hermeskotlin.core.media.GatewayFileKind
import dev.hermeskotlin.designsystem.accent
import dev.hermeskotlin.designsystem.accentSoft
import dev.hermeskotlin.designsystem.accentText
import dev.hermeskotlin.designsystem.background
import dev.hermeskotlin.designsystem.bodySmall
import dev.hermeskotlin.designsystem.caption
import dev.hermeskotlin.designsystem.code
import dev.hermeskotlin.designsystem.colors
import dev.hermeskotlin.designsystem.components.IconButton
import dev.hermeskotlin.designsystem.components.MarkdownText
import dev.hermeskotlin.designsystem.components.Spinner
import dev.hermeskotlin.designsystem.components.Tooltip
import dev.hermeskotlin.designsystem.components.handCursor
import dev.hermeskotlin.designsystem.components.plainTextClipEntry
import dev.hermeskotlin.designsystem.danger
import dev.hermeskotlin.designsystem.onAccent
import dev.hermeskotlin.designsystem.radii
import dev.hermeskotlin.designsystem.radiusMedium
import dev.hermeskotlin.designsystem.radiusSmall
import dev.hermeskotlin.designsystem.stroke
import dev.hermeskotlin.designsystem.surface
import dev.hermeskotlin.designsystem.surface2
import dev.hermeskotlin.designsystem.text as textColor
import dev.hermeskotlin.designsystem.textMuted
import dev.hermeskotlin.designsystem.textSecondary
import dev.hermeskotlin.designsystem.textTertiary
import dev.hermeskotlin.designsystem.title
import dev.hermeskotlin.designsystem.typography
import dev.hermeskotlin.ui.CopyableOnDesktop
import dev.hermeskotlin.ui.clearOfWindowControls
import dev.hermeskotlin.ui.isDesktop
import dev.hermeskotlin.ui.resources.Res
import dev.hermeskotlin.ui.resources.chat_artifacts_editing
import dev.hermeskotlin.ui.resources.chat_artifacts_empty_body
import dev.hermeskotlin.ui.resources.chat_artifacts_empty_title
import dev.hermeskotlin.ui.resources.chat_artifacts_modified
import dev.hermeskotlin.ui.resources.chat_artifacts_no_preview
import dev.hermeskotlin.ui.resources.chat_artifacts_referenced
import dev.hermeskotlin.ui.resources.chat_artifacts_title
import dev.hermeskotlin.ui.resources.chat_artifacts_uploads
import dev.hermeskotlin.ui.resources.chat_close
import dev.hermeskotlin.ui.resources.chat_kind_file
import dev.hermeskotlin.ui.resources.chat_kind_pdf
import dev.hermeskotlin.ui.resources.chat_kind_picture
import dev.hermeskotlin.ui.resources.chat_link_copy
import dev.hermeskotlin.ui.resources.chat_link_open
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_copy
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_empty_body
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_empty_title
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_no_match
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_open
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_placeholder
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_search
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_send
import dev.hermeskotlin.ui.resources.chat_sidebar_btw_thinking
import dev.hermeskotlin.ui.resources.chat_sidebar_clear_filter
import dev.hermeskotlin.ui.resources.chat_sidebar_links_empty_body
import dev.hermeskotlin.ui.resources.chat_sidebar_links_empty_title
import dev.hermeskotlin.ui.resources.chat_sidebar_links_jump
import dev.hermeskotlin.ui.resources.chat_sidebar_links_no_match
import dev.hermeskotlin.ui.resources.chat_sidebar_links_older_note
import dev.hermeskotlin.ui.resources.chat_sidebar_links_search
import dev.hermeskotlin.ui.resources.chat_sidebar_links_sender_agent
import dev.hermeskotlin.ui.resources.chat_sidebar_links_sender_you
import dev.hermeskotlin.ui.resources.chat_sidebar_tab_btw
import dev.hermeskotlin.ui.resources.chat_sidebar_tab_files
import dev.hermeskotlin.ui.resources.chat_sidebar_tab_links
import dev.hermeskotlin.ui.sessions.RowContextMenu
import dev.hermeskotlin.ui.sessions.RowMenuItem
import dev.hermeskotlin.ui.sessions.onSecondaryPress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Tabs in the chat's right-hand inspector sidebar. */
internal enum class RightSidebarTab { Files, Links, Aside }

/**
 * Right-sidebar inspector showing per-conversation file artifacts, shared web links, and `/btw`
 * side questions. The `BTW` tab stays hidden until a side question exists or the user opens it.
 */
@Composable
internal fun ArtifactHistoryPanel(
    artifacts: ChatArtifacts,
    onOpenFile: (GatewayFile) -> Unit,
    onOpenImage: (ViewerImage) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    asides: List<AsideItem> = emptyList(),
    selectedTab: RightSidebarTab = RightSidebarTab.Files,
    onSelectTab: ((RightSidebarTab) -> Unit)? = null,
    onJumpToMessage: ((String) -> Unit)? = null,
    onAskAside: ((String) -> Unit)? = null,
    canAskAside: Boolean = true,
    olderMessages: Boolean = false,
) {
    var localTab by remember(selectedTab) { mutableStateOf(selectedTab) }
    val activeTab = if (onSelectTab != null) selectedTab else localTab
    val selectTab: (RightSidebarTab) -> Unit = { tab ->
        if (onSelectTab != null) onSelectTab(tab) else localTab = tab
    }

    val showAsideTab = asides.isNotEmpty() || activeTab == RightSidebarTab.Aside
    val anyAsideRunning = asides.any { it.running }

    Column(modifier.fillMaxSize().background(Theme[colors][background]).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().clearOfWindowControls().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UnstyledIcon(Lucide.PanelRight, contentDescription = null, tint = Theme[colors][textSecondary], modifier = Modifier.size(18.dp))
            Text(
                stringResource(Res.string.chat_artifacts_title),
                style = Theme[typography][title].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (!showAsideTab && onAskAside != null) {
                val btwOpenLabel = stringResource(Res.string.chat_sidebar_btw_open)
                Tooltip(if (isDesktop) btwOpenLabel else "") {
                    IconButton(
                        icon = Lucide.MessageCircleQuestion,
                        contentDescription = btwOpenLabel,
                        onClick = { selectTab(RightSidebarTab.Aside) },
                        tint = Theme[colors][textSecondary],
                    )
                }
            }
            IconButton(Lucide.X, contentDescription = stringResource(Res.string.chat_close), onClick = onClose, tint = Theme[colors][textSecondary])
        }

        SidebarTabStrip(
            activeTab = activeTab,
            fileCount = artifacts.fileCount,
            linkCount = artifacts.links.size,
            asideCount = asides.size,
            showAsideTab = showAsideTab,
            asideRunning = anyAsideRunning,
            onSelect = selectTab,
        )

        when (activeTab) {
            RightSidebarTab.Files -> FilesTabBody(
                artifacts = artifacts,
                onOpenFile = onOpenFile,
                onOpenImage = onOpenImage,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            RightSidebarTab.Links -> LinksTabBody(
                links = artifacts.links,
                olderMessages = olderMessages,
                onJumpToMessage = onJumpToMessage,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            RightSidebarTab.Aside -> AsideTabBody(
                asides = asides,
                onAskAside = onAskAside,
                canAskAside = canAskAside,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun SidebarTabStrip(
    activeTab: RightSidebarTab,
    fileCount: Int,
    linkCount: Int,
    asideCount: Int,
    showAsideTab: Boolean,
    asideRunning: Boolean,
    onSelect: (RightSidebarTab) -> Unit,
) {
    val containerShape = RoundedCornerShape(Theme[radii][radiusMedium])
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .background(Theme[colors][surface2], containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SidebarTabButton(
            label = stringResource(Res.string.chat_sidebar_tab_files),
            count = fileCount,
            selected = activeTab == RightSidebarTab.Files,
            onClick = { onSelect(RightSidebarTab.Files) },
            modifier = Modifier.weight(1f),
        )
        SidebarTabButton(
            label = stringResource(Res.string.chat_sidebar_tab_links),
            count = linkCount,
            selected = activeTab == RightSidebarTab.Links,
            onClick = { onSelect(RightSidebarTab.Links) },
            modifier = Modifier.weight(1f),
        )
        if (showAsideTab) {
            SidebarTabButton(
                label = stringResource(Res.string.chat_sidebar_tab_btw),
                count = asideCount,
                selected = activeTab == RightSidebarTab.Aside,
                running = asideRunning,
                onClick = { onSelect(RightSidebarTab.Aside) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SidebarTabButton(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    running: Boolean = false,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    Row(
        modifier
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(Theme[colors][surface], shape).border(1.dp, Theme[colors][stroke], shape)
                } else {
                    Modifier
                },
            )
            .handCursor()
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = Theme[typography][caption].copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) Theme[colors][textColor] else Theme[colors][textSecondary],
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (running) {
            Spinner(Modifier.size(11.dp))
        } else if (count > 0) {
            Box(
                Modifier
                    .background(if (selected) Theme[colors][accentSoft] else Theme[colors][background], RoundedCornerShape(Theme[radii][radiusSmall]))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    count.toString(),
                    style = Theme[typography][caption],
                    color = if (selected) Theme[colors][accentText] else Theme[colors][textTertiary],
                )
            }
        }
    }
}

@Composable
private fun FilesTabBody(
    artifacts: ChatArtifacts,
    onOpenFile: (GatewayFile) -> Unit,
    onOpenImage: (ViewerImage) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!artifacts.hasFiles) {
        SidebarEmptyState(
            title = stringResource(Res.string.chat_artifacts_empty_title),
            body = stringResource(Res.string.chat_artifacts_empty_body),
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (artifacts.modifiedFiles.isNotEmpty()) {
            item(key = "header-modified") {
                SectionHeader(stringResource(Res.string.chat_artifacts_modified), artifacts.modifiedFiles.size)
            }
            items(artifacts.modifiedFiles, key = { "mod|${it.path}" }) { entry ->
                FileArtifactRow(
                    file = GatewayFile(entry.path),
                    name = entry.name,
                    subtitle = if (entry.running) stringResource(Res.string.chat_artifacts_editing) else entry.folder.ifEmpty { "/" },
                    running = entry.running,
                    onOpenFile = onOpenFile,
                    onOpenImage = onOpenImage,
                )
            }
        }

        if (artifacts.uploads.isNotEmpty()) {
            item(key = "header-uploads") {
                if (artifacts.modifiedFiles.isNotEmpty()) Spacer(Modifier.height(6.dp))
                SectionHeader(stringResource(Res.string.chat_artifacts_uploads), artifacts.uploads.size)
            }
            items(artifacts.uploads, key = { "up|${it.gatewayPath ?: it.attachment.key}|${it.attachment.key}" }) { entry ->
                val att = entry.attachment
                val file = entry.gatewayPath?.let(::GatewayFile)
                val kindWord = when (att.kind) {
                    AttachmentKind.Image -> stringResource(Res.string.chat_kind_picture)
                    AttachmentKind.Pdf -> stringResource(Res.string.chat_kind_pdf)
                    AttachmentKind.File -> stringResource(Res.string.chat_kind_file)
                }
                val subtitle = if (entry.canPreview) kindWord else "$kindWord · ${stringResource(Res.string.chat_artifacts_no_preview)}"
                ArtifactRow(
                    name = att.name,
                    subtitle = subtitle,
                    icon = file?.let { kindIcon(it.kind) } ?: when (att.kind) {
                        AttachmentKind.Image -> Lucide.FileImage
                        AttachmentKind.Pdf -> kindIcon(GatewayFileKind.Pdf)
                        AttachmentKind.File -> kindIcon(GatewayFileKind.Other)
                    },
                    thumbnail = att.thumbnail ?: att.original,
                    enabled = entry.canPreview,
                    onClick = {
                        when {
                            att.kind == AttachmentKind.Image ->
                                onOpenImage(ViewerImage(att.name, source = att.gatewayPath, bytes = att.original))
                            file != null -> onOpenFile(file)
                        }
                    },
                )
            }
        }

        if (artifacts.referencedFiles.isNotEmpty()) {
            item(key = "header-referenced") {
                if (artifacts.modifiedFiles.isNotEmpty() || artifacts.uploads.isNotEmpty()) Spacer(Modifier.height(6.dp))
                SectionHeader(stringResource(Res.string.chat_artifacts_referenced), artifacts.referencedFiles.size)
            }
            items(artifacts.referencedFiles, key = { "ref|${it.path}" }) { entry ->
                FileArtifactRow(
                    file = GatewayFile(entry.path, entry.line),
                    name = entry.name,
                    subtitle = entry.folder.ifEmpty { "/" },
                    onOpenFile = onOpenFile,
                    onOpenImage = onOpenImage,
                )
            }
        }
    }
}

@Composable
private fun LinksTabBody(
    links: List<ChatLinkArtifact>,
    olderMessages: Boolean,
    onJumpToMessage: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (links.isEmpty()) {
        SidebarEmptyState(
            title = stringResource(Res.string.chat_sidebar_links_empty_title),
            body = stringResource(Res.string.chat_sidebar_links_empty_body),
            modifier = modifier,
        )
        return
    }

    val query = remember { TextFieldState() }
    val needle = query.text.toString().trim()
    val youWord = stringResource(Res.string.chat_sidebar_links_sender_you)
    val agentWord = stringResource(Res.string.chat_sidebar_links_sender_agent)
    val filtered = remember(links, needle, youWord, agentWord) {
        if (needle.isEmpty()) links
        else links.filter { item ->
            val senderLabel = if (item.sender == LinkSender.User) youWord else agentWord
            item.url.contains(needle, ignoreCase = true) ||
                item.host.contains(needle, ignoreCase = true) ||
                item.label?.contains(needle, ignoreCase = true) == true ||
                senderLabel.contains(needle, ignoreCase = true)
        }
    }

    Column(modifier) {
        SidebarFilterField(
            state = query,
            placeholder = stringResource(Res.string.chat_sidebar_links_search),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
        )
        if (filtered.isEmpty()) {
            SidebarEmptyState(
                title = stringResource(Res.string.chat_sidebar_links_no_match),
                body = null,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { "link|${it.url}" }) { entry ->
                    LinkArtifactRow(
                        link = entry,
                        senderLabel = if (entry.sender == LinkSender.User) youWord else agentWord,
                        onJumpToMessage = onJumpToMessage,
                    )
                }
                if (olderMessages) {
                    item(key = "links-older-note") {
                        Text(
                            stringResource(Res.string.chat_sidebar_links_older_note),
                            style = Theme[typography][caption],
                            color = Theme[colors][textTertiary],
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkArtifactRow(
    link: ChatLinkArtifact,
    senderLabel: String,
    onJumpToMessage: ((String) -> Unit)?,
) {
    val uris = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(link.url) { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val open = { runCatching { uris.openUri(link.url) }; Unit }
    val copy = {
        scope.launch {
            clipboard.setClipEntry(plainTextClipEntry(link.url))
            copied = true
            delay(1_500)
            copied = false
        }
        Unit
    }

    val openLabel = stringResource(Res.string.chat_link_open)
    val copyLabel = stringResource(Res.string.chat_link_copy)
    val jumpLabel = stringResource(Res.string.chat_sidebar_links_jump)

    RowContextMenu(menuOpen, onDismiss = { menuOpen = false }) {
        buildList {
            add(RowMenuItem(openLabel, Lucide.ExternalLink, run = open))
            add(RowMenuItem(copyLabel, Lucide.Link, run = copy))
            if (onJumpToMessage != null) {
                add(RowMenuItem(jumpLabel, Lucide.CornerUpLeft) { onJumpToMessage(link.messageKey) })
            }
        }
    }

    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val iconBoxShape = RoundedCornerShape(Theme[radii][radiusSmall])
    val displayUrl = remember(link.url) { link.url.removePrefix("https://").removePrefix("http://") }
    val primaryText = link.label ?: link.host

    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .then(if (isDesktop) Modifier.onSecondaryPress { menuOpen = true } else Modifier)
            .handCursor()
            .clickable(role = Role.Button, onClick = open)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(32.dp).background(Theme[colors][accentSoft], iconBoxShape),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(Lucide.Globe, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    primaryText,
                    style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                    color = Theme[colors][textColor],
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                SenderPill(label = senderLabel, isUser = link.sender == LinkSender.User)
            }
            Text(
                displayUrl,
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            CompactRowAction(
                icon = if (copied) Lucide.Check else Lucide.Copy,
                contentDescription = copyLabel,
                tint = if (copied) Theme[colors][accentText] else Theme[colors][textSecondary],
                onClick = copy,
            )
            if (onJumpToMessage != null) {
                CompactRowAction(
                    icon = Lucide.CornerUpLeft,
                    contentDescription = jumpLabel,
                    tint = Theme[colors][textSecondary],
                    onClick = { onJumpToMessage(link.messageKey) },
                )
            }
        }
    }
}

@Composable
private fun SenderPill(label: String, isUser: Boolean) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    Box(
        Modifier
            .background(if (isUser) Theme[colors][accentSoft] else Theme[colors][surface2], shape)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            label,
            style = Theme[typography][caption].copy(fontWeight = FontWeight.Medium),
            color = if (isUser) Theme[colors][accentText] else Theme[colors][textSecondary],
            maxLines = 1,
        )
    }
}

@Composable
private fun CompactRowAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    Tooltip(if (isDesktop) contentDescription else "") {
        Box(
            Modifier
                .size(28.dp)
                .clip(shape)
                .handCursor()
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun AsideTabBody(
    asides: List<AsideItem>,
    onAskAside: ((String) -> Unit)?,
    canAskAside: Boolean,
    modifier: Modifier = Modifier,
) {
    val filter = remember { TextFieldState() }
    val needle = filter.text.toString().trim()
    val filtered = remember(asides, needle) {
        if (needle.isEmpty()) asides
        else asides.filter {
            it.question.contains(needle, ignoreCase = true) || it.answer.contains(needle, ignoreCase = true)
        }
    }
    val listState = rememberLazyListState()
    val draft = remember { TextFieldState() }
    val inputFocus = remember { FocusRequester() }

    LaunchedEffect(asides.size, asides.lastOrNull()?.answer?.length) {
        if (needle.isEmpty() && filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.lastIndex)
        }
    }
    LaunchedEffect(asides.isEmpty(), onAskAside != null) {
        if (isDesktop && asides.isEmpty() && onAskAside != null && canAskAside) {
            runCatching { inputFocus.requestFocus() }
        }
    }

    Column(modifier) {
        if (asides.isNotEmpty()) {
            SidebarFilterField(
                state = filter,
                placeholder = stringResource(Res.string.chat_sidebar_btw_search),
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
            )
        }

        when {
            asides.isEmpty() -> SidebarEmptyState(
                title = stringResource(Res.string.chat_sidebar_btw_empty_title),
                body = stringResource(Res.string.chat_sidebar_btw_empty_body),
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            filtered.isEmpty() -> SidebarEmptyState(
                title = stringResource(Res.string.chat_sidebar_btw_no_match),
                body = null,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.key }) { item ->
                    AsideCard(item = item)
                }
            }
        }

        if (onAskAside != null) {
            AsideQuickComposer(
                state = draft,
                enabled = canAskAside,
                focusRequester = inputFocus,
                onSubmit = { text ->
                    onAskAside(text)
                    draft.clearText()
                },
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun AsideCard(item: AsideItem) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(item.key) { mutableStateOf(false) }
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val pillShape = RoundedCornerShape(Theme[radii][radiusSmall])
    val copyLabel = stringResource(Res.string.chat_sidebar_btw_copy)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Theme[colors][surface2])
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .background(Theme[colors][accentSoft], pillShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    "/btw",
                    style = Theme[typography][code].copy(fontWeight = FontWeight.SemiBold),
                    color = Theme[colors][accentText],
                )
            }
            Text(
                item.question.ifBlank { "/btw" },
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][textColor],
                modifier = Modifier.weight(1f),
            )
            when {
                item.running -> Spinner(Modifier.size(14.dp).padding(top = 2.dp))
                item.answer.isNotEmpty() -> CompactRowAction(
                    icon = if (copied) Lucide.Check else Lucide.Copy,
                    contentDescription = copyLabel,
                    tint = if (copied) Theme[colors][accentText] else Theme[colors][textSecondary],
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(plainTextClipEntry(item.answer))
                            copied = true
                            delay(1_500)
                            copied = false
                        }
                    },
                )
            }
        }

        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp)) {
            when {
                item.failed -> Text(
                    item.answer,
                    style = Theme[typography][bodySmall],
                    color = Theme[colors][danger],
                )
                item.answer.isNotEmpty() -> CopyableOnDesktop {
                    MarkdownText(
                        text = remember(item.answer) { linkFileUris(item.answer) },
                        textStyle = Theme[typography][bodySmall],
                    )
                }
                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spinner(Modifier.size(12.dp))
                    Text(
                        stringResource(Res.string.chat_sidebar_btw_thinking),
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                    )
                }
            }
        }
    }
}

@Composable
private fun AsideQuickComposer(
    state: TextFieldState,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val trimmed = state.text.toString().trim()
    val canSend = enabled && trimmed.isNotEmpty()
    val send = {
        if (canSend) onSubmit(trimmed)
    }

    Row(
        modifier
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        UnstyledTextField(
            state = state,
            enabled = enabled,
            textStyle = Theme[typography][bodySmall],
            textColor = Theme[colors][textColor],
            cursorBrush = SolidColor(Theme[colors][accent]),
            selectionColors = LocalTextSelectionColors.current,
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (isDesktop && event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed
                    ) {
                        send()
                        true
                    } else {
                        false
                    }
                },
        ) {
            TextInput(
                placeholder = {
                    Text(
                        stringResource(Res.string.chat_sidebar_btw_placeholder),
                        style = Theme[typography][bodySmall],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        val sendShape = RoundedCornerShape(Theme[radii][radiusSmall])
        val sendLabel = stringResource(Res.string.chat_sidebar_btw_send)
        Box(
            Modifier
                .size(28.dp)
                .clip(sendShape)
                .background(if (canSend) Theme[colors][accent] else Theme[colors][surface2], sendShape)
                .handCursor(canSend)
                .clickable(enabled = canSend, role = Role.Button, onClick = send),
            contentAlignment = Alignment.Center,
        ) {
            UnstyledIcon(
                Lucide.ArrowUp,
                contentDescription = sendLabel,
                tint = if (canSend) Theme[colors][onAccent] else Theme[colors][textMuted],
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun SidebarFilterField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusSmall])
    Row(
        modifier
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .padding(start = 9.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        UnstyledIcon(Lucide.Search, contentDescription = null, tint = Theme[colors][textTertiary], modifier = Modifier.size(14.dp))
        UnstyledTextField(
            state = state,
            textStyle = Theme[typography][caption],
            textColor = Theme[colors][textColor],
            cursorBrush = SolidColor(Theme[colors][accent]),
            selectionColors = LocalTextSelectionColors.current,
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.weight(1f),
        ) {
            TextInput(
                placeholder = {
                    Text(
                        placeholder,
                        style = Theme[typography][caption],
                        color = Theme[colors][textTertiary],
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        if (state.text.isNotEmpty()) {
            val clearLabel = stringResource(Res.string.chat_sidebar_clear_filter)
            Box(
                Modifier
                    .size(22.dp)
                    .clip(shape)
                    .handCursor()
                    .clickable(role = Role.Button) { state.clearText() },
                contentAlignment = Alignment.Center,
            ) {
                UnstyledIcon(Lucide.X, contentDescription = clearLabel, tint = Theme[colors][textTertiary], modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun SidebarEmptyState(
    title: String,
    body: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.SemiBold),
                color = Theme[colors][textSecondary],
                textAlign = TextAlign.Center,
            )
            if (body != null) {
                Text(
                    body,
                    style = Theme[typography][caption],
                    color = Theme[colors][textTertiary],
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun FileArtifactRow(
    file: GatewayFile,
    name: String,
    subtitle: String,
    running: Boolean = false,
    onOpenFile: (GatewayFile) -> Unit,
    onOpenImage: (ViewerImage) -> Unit,
) {
    ArtifactRow(
        name = name,
        subtitle = subtitle,
        icon = kindIcon(file.kind),
        running = running,
        enabled = true,
        onClick = {
            if (file.kind == GatewayFileKind.Image) onOpenImage(ViewerImage(name, source = file.path))
            else onOpenFile(file)
        },
    )
}

@Composable
private fun SectionHeader(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label,
            style = Theme[typography][caption].copy(fontWeight = FontWeight.SemiBold),
            color = Theme[colors][textTertiary],
        )
        Box(
            Modifier
                .background(Theme[colors][surface2], RoundedCornerShape(Theme[radii][radiusSmall]))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(count.toString(), style = Theme[typography][caption], color = Theme[colors][textSecondary])
        }
    }
}

@Composable
private fun ArtifactRow(
    name: String,
    subtitle: String,
    icon: ImageVector,
    thumbnail: ByteArray? = null,
    running: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Theme[radii][radiusMedium])
    val iconBoxShape = RoundedCornerShape(Theme[radii][radiusSmall])
    val thumbBitmap = thumbnail?.let { rememberImageBitmap(it, maxEdge = 96) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme[colors][surface], shape)
            .border(1.dp, Theme[colors][stroke], shape)
            .alpha(if (enabled) 1f else 0.6f)
            .handCursor(enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (thumbBitmap != null) {
            Image(
                bitmap = thumbBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(32.dp).clip(iconBoxShape).border(1.dp, Theme[colors][stroke], iconBoxShape),
            )
        } else {
            Box(
                Modifier.size(32.dp).background(Theme[colors][accentSoft], iconBoxShape),
                contentAlignment = Alignment.Center,
            ) {
                UnstyledIcon(icon, contentDescription = null, tint = Theme[colors][accentText], modifier = Modifier.size(16.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name,
                style = Theme[typography][bodySmall].copy(fontWeight = FontWeight.Medium),
                color = Theme[colors][textColor],
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = Theme[typography][caption],
                color = Theme[colors][textTertiary],
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        when {
            running -> Spinner(Modifier.size(14.dp))
            enabled -> UnstyledIcon(Lucide.ChevronRight, contentDescription = null, tint = Theme[colors][textMuted], modifier = Modifier.size(15.dp))
        }
    }
}
