package com.example.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.player.model.MenuIcon
import com.example.player.model.MenuItem
import com.example.player.model.NavDirection
import com.example.ui.theme.LcdBatteryBody
import com.example.ui.theme.LcdBatteryFillBottom
import com.example.ui.theme.LcdBatteryFillTop
import com.example.ui.theme.LcdBgBottom
import com.example.ui.theme.LcdBgTop
import com.example.ui.theme.LcdCobaltAccent
import com.example.ui.theme.LcdDivider
import com.example.ui.theme.LcdFooterBg
import com.example.ui.theme.LcdFooterBorder
import com.example.ui.theme.LcdHeaderBorder
import com.example.ui.theme.LcdHeaderBottom
import com.example.ui.theme.LcdHeaderMid
import com.example.ui.theme.LcdHeaderTop
import com.example.ui.theme.LcdInkMuted
import com.example.ui.theme.LcdInkPrimary
import com.example.ui.theme.LcdInkSecondary
import com.example.ui.theme.LcdPlayGreen
import com.example.ui.theme.LcdSelectBottom
import com.example.ui.theme.LcdSelectHighlight
import com.example.ui.theme.LcdSelectMid
import com.example.ui.theme.LcdSelectText
import com.example.ui.theme.LcdSelectTop
import com.example.ui.theme.LcdThumbBottom
import com.example.ui.theme.LcdThumbTop
import com.example.ui.theme.LcdToastBg
import com.example.ui.theme.LcdToastText
import com.example.ui.theme.LcdTrackBg
import com.example.ui.theme.LcdTrackBorder
import com.example.ui.theme.ScreenBezelEdge
import com.example.ui.theme.ScreenBezelOuter

@Composable
fun LcdScreen(
    state: ClickDeckUiState,
    onItemTap: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSearchQuerySubmit: (String) -> Unit = {},
    onDismissSearchOverlay: () -> Unit = {},
    onOpenDownloadQueue: () -> Unit = {},
    onRetryDeviceScan: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onViewSongsAfterScan: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val bezelShape = RoundedCornerShape(18.dp)
    val lcdShape = RoundedCornerShape(10.dp)

    // Recessed glossy bezel frame
    Box(
        modifier = modifier
            .shadow(elevation = 10.dp, shape = bezelShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(bezelShape)
            .background(ScreenBezelOuter)
            .border(width = 1.5.dp, color = ScreenBezelEdge, shape = bezelShape)
            .padding(8.dp)
            .testTag("lcd_bezel"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(lcdShape)
                .background(Brush.verticalGradient(listOf(LcdBgTop, LcdBgBottom)))
                .border(width = 1.dp, color = Color(0xFF0E1217), shape = lcdShape)
                .testTag("lcd_screen"),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    title = state.title,
                    isPlaying = state.isPlaying,
                    multiplier = state.scrollFeedback.multiplier,
                    isRotating = state.scrollFeedback.isRotating,
                )

                if (state.isImporting) {
                    LinearProgressIndicator(
                        color = LcdCobaltAccent,
                        trackColor = LcdTrackBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .testTag("lcd_import_progress"),
                    )
                }

                val activeDownloads = state.onlineState.downloadQueue.activeCount
                if (activeDownloads > 1 && state.currentRoute != com.example.player.model.ScreenRoute.DownloadQueue) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF1F4E8C))
                            .clickable(onClick = onOpenDownloadQueue)
                            .padding(horizontal = 10.dp, vertical = 14.dp)
                            .testTag("lcd_downloading_strip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.downloading_strip_label, activeDownloads),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                // Screen body: animated stack view + Now Playing modal overlay (not a stack entry)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    AnimatedContent(
                        targetState = state.currentRoute.stackKey,
                        transitionSpec = {
                            val dir = if (state.navDirection == NavDirection.POP) -1 else 1
                            (slideInHorizontally(animationSpec = tween(210)) { fullW -> dir * fullW } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(animationSpec = tween(210)) { fullW -> -dir * fullW } + fadeOut(tween(140)))
                        },
                        label = "lcd_stack_transition",
                    ) { targetKey ->
                        if (targetKey == com.example.player.model.ScreenRoute.DeviceScan.stackKey) {
                            DeviceScanScreen(
                                phase = state.scanPhase,
                                onRetry = onRetryDeviceScan,
                                onOpenSettings = onOpenAppSettings,
                                onViewSongs = onViewSongsAfterScan,
                            )
                        } else {
                            LcdMenuListContent(
                                items = state.currentItems,
                                selectedIndex = state.selectedIndex,
                                onItemTap = onItemTap,
                            )
                        }
                    }

                    // Modal overlay for Now Playing
                    this@Column.AnimatedVisibility(
                        visible = state.isNowPlayingOpen,
                        enter = slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(180)),
                        exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(140)),
                    ) {
                        NowPlayingModal(
                            playerState = state.playerState,
                            onToggleShuffle = onToggleShuffle,
                            onToggleRepeat = onToggleRepeat,
                            onSeekFraction = onSeekFraction,
                        )
                    }

                    // Text input overlay for external catalog search
                    this@Column.AnimatedVisibility(
                        visible = state.onlineState.isSearchOverlayOpen,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120)),
                    ) {
                        OnlineSearchOverlay(
                            initialQuery = state.onlineState.searchQuery,
                            providerName = state.onlineState.providerName,
                            onSubmit = onSearchQuerySubmit,
                            onDismiss = onDismissSearchOverlay,
                        )
                    }
                }

                // Compact retro footer displaying live stack breadcrumb & cursor index
                LcdNavigationFooter(
                    breadcrumb = state.stackBreadcrumb,
                    selectedIndex = state.selectedIndex,
                    totalItems = state.currentItems.size,
                    isNowPlayingOpen = state.isNowPlayingOpen,
                    multiplier = state.scrollFeedback.multiplier,
                    isRotating = state.scrollFeedback.isRotating,
                )
            }

            // Ephemeral action banner for button presses
            AnimatedVisibility(
                visible = state.statusBanner != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 30.dp, start = 12.dp, end = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(LcdToastBg)
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("lcd_action_banner"),
                ) {
                    Text(
                        text = state.statusBanner.orEmpty(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = LcdToastText,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Subtle diagonal glass glare overlay (non-interactive)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glarePath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width * 0.62f, 0f)
                    lineTo(size.width * 0.28f, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(
                    path = glarePath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0x16FFFFFF), Color(0x04FFFFFF), Color.Transparent),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.55f, size.height * 0.65f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun LcdMenuListContent(
    items: List<MenuItem>,
    selectedIndex: Int,
    onItemTap: (Int) -> Unit,
) {
    val listState = rememberLazyListState()

    // Keep the wheel-selected item visible inside the LCD window
    LaunchedEffect(selectedIndex, items.size) {
        if (items.isEmpty()) return@LaunchedEffect
        val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty()) {
            listState.scrollToItem(safeIdx)
            return@LaunchedEffect
        }
        val firstVisible = visibleItems.first().index
        val lastFullyVisible = visibleItems
            .lastOrNull { it.offset + it.size <= listState.layoutInfo.viewportEndOffset }
            ?.index ?: visibleItems.last().index

        if (safeIdx < firstVisible) {
            listState.scrollToItem(safeIdx)
        } else if (safeIdx > lastFullyVisible) {
            val delta = safeIdx - lastFullyVisible
            listState.scrollToItem((firstVisible + delta).coerceAtMost(items.lastIndex))
        }
    }

    if (items.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.empty_list_message),
                style = MaterialTheme.typography.bodyMedium.copy(color = LcdInkMuted),
            )
        }
        return
    }

    val isSingleEmptyPrompt = items.size == 1 && (
        items.first().id.endsWith("_import_prompt") || items.first().id == "playlists_empty"
    )

    Row(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("lcd_list"),
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.id },
            ) { index, item ->
                LcdMenuRow(
                    index = index,
                    item = item,
                    isSelected = index == selectedIndex,
                    onClick = { onItemTap(index) },
                )
            }

            if (isSingleEmptyPrompt) {
                item(key = "lcd_empty_state_hint") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x142E74CE))
                                .border(1.dp, Color(0x332E74CE), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (items.first().id == "playlists_empty") {
                                    Icons.Rounded.QueueMusic
                                } else {
                                    Icons.Rounded.LibraryMusic
                                },
                                contentDescription = null,
                                tint = LcdCobaltAccent,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (items.first().id == "playlists_empty") {
                                "No playlists saved yet"
                            } else {
                                "Your offline library is empty"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = LcdInkPrimary,
                                fontSize = 13.sp,
                            ),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (items.first().id == "playlists_empty") {
                                "Imported audio files show up under Songs, Albums, and Artists."
                            } else {
                                "Tap SELECT above or share mp3, m4a, wav, flac, or ogg files from another app."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = LcdInkMuted,
                                fontSize = 11.sp,
                            ),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (items.size > 6) {
            LcdScrollbar(
                selectedIndex = selectedIndex,
                totalItems = items.size,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp, horizontal = 3.dp)
                    .width(8.dp),
            )
        }
    }
}

@Composable
private fun LcdStatusBar(
    title: String,
    isPlaying: Boolean,
    multiplier: Int,
    isRotating: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(LcdHeaderTop, LcdHeaderMid, LcdHeaderBottom),
                    ),
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(42.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = stringResource(
                        if (isPlaying) R.string.status_playing else R.string.status_paused,
                    ),
                    tint = if (isPlaying) LcdPlayGreen else LcdInkSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .testTag("lcd_playback_icon"),
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = LcdInkPrimary,
                    fontSize = 14.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .testTag("lcd_header_title"),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.width(52.dp),
            ) {
                if (isRotating && multiplier > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(LcdCobaltAccent)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                            .testTag("lcd_accel_badge"),
                    ) {
                        Text(
                            text = "${multiplier}x",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                }
                val batteryDesc = stringResource(R.string.status_battery)
                Canvas(
                    modifier = Modifier
                        .size(width = 22.dp, height = 11.dp)
                        .semantics { contentDescription = batteryDesc },
                ) {
                    val bodyW = size.width - 2.5.dp.toPx()
                    val stroke = 1.2.dp.toPx()
                    drawRoundRect(
                        color = LcdBatteryBody,
                        topLeft = Offset(0f, 0f),
                        size = Size(bodyW, size.height),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        style = Stroke(width = stroke),
                    )
                    drawRoundRect(
                        color = LcdBatteryBody,
                        topLeft = Offset(bodyW + 0.5.dp.toPx(), size.height * 0.28f),
                        size = Size(2.dp.toPx(), size.height * 0.44f),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                    val inset = 2.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(LcdBatteryFillTop, LcdBatteryFillBottom)),
                        topLeft = Offset(inset, inset),
                        size = Size((bodyW - inset * 2) * 0.85f, size.height - inset * 2),
                        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = LcdHeaderBorder)
    }
}

@Composable
private fun LcdMenuRow(
    index: Int,
    item: MenuItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val rowBgModifier = if (isSelected) {
        Modifier.background(
            Brush.verticalGradient(listOf(LcdSelectTop, LcdSelectMid, LcdSelectBottom)),
        )
    } else {
        Modifier.background(Color.Transparent)
    }

    val rowHeight = if (item.subtitle != null) 48.dp else 44.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(rowBgModifier)
            .clickable(onClick = onClick)
            .testTag(if (isSelected) "lcd_row_selected" else "lcd_row_$index"),
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(LcdSelectHighlight),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.icon != null) {
                Icon(
                    imageVector = menuIconVector(item.icon),
                    contentDescription = null,
                    tint = if (isSelected) LcdSelectText else LcdInkSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = if (isSelected) LcdSelectText else LcdInkPrimary,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle != null) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = when {
                                isSelected -> Color(0xE0FFFFFF)
                                item.isFailed -> Color(0xFFB3261E)
                                else -> LcdInkSecondary
                            },
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.progress != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    LinearProgressIndicator(
                        progress = { item.progress.coerceIn(0f, 1f) },
                        color = if (isSelected) Color.White else LcdCobaltAccent,
                        trackColor = if (isSelected) Color(0x44FFFFFF) else LcdTrackBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .testTag("lcd_row_progress_$index"),
                    )
                }
            }

            if (item.trailingText != null) {
                Text(
                    text = item.trailingText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = when {
                            isSelected -> Color(0xDDFFFFFF)
                            item.isFailed -> Color(0xFFB3261E)
                            else -> LcdInkMuted
                        },
                        fontWeight = if (item.isFailed) FontWeight.Bold else FontWeight.Normal,
                    ),
                )
                Spacer(modifier = Modifier.width(3.dp))
            }

            if (item.showChevron) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = if (isSelected) LcdSelectText else LcdInkMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (!isSelected) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = LcdDivider,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private fun menuIconVector(icon: MenuIcon): ImageVector = when (icon) {
    MenuIcon.MUSIC -> Icons.Rounded.LibraryMusic
    MenuIcon.SONGS -> Icons.Rounded.MusicNote
    MenuIcon.ALBUMS -> Icons.Rounded.Album
    MenuIcon.ARTISTS -> Icons.Rounded.Person
    MenuIcon.PLAYLISTS -> Icons.Rounded.QueueMusic
    MenuIcon.SHUFFLE -> Icons.Rounded.Shuffle
    MenuIcon.NOW_PLAYING -> Icons.Rounded.GraphicEq
    MenuIcon.SETTINGS -> Icons.Rounded.Settings
    MenuIcon.INFO -> Icons.Rounded.Info
    MenuIcon.TRACK -> Icons.Rounded.MusicNote
    MenuIcon.IMPORT -> Icons.Rounded.AudioFile
    MenuIcon.ONLINE -> Icons.Rounded.Public
    MenuIcon.SEARCH -> Icons.Rounded.Search
    MenuIcon.DOWNLOAD -> Icons.Rounded.CloudDownload
    MenuIcon.SCAN -> Icons.Rounded.Radar
}

@Composable
private fun LcdScrollbar(
    selectedIndex: Int,
    totalItems: Int,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val fraction = if (totalItems <= 1) 0f else selectedIndex.toFloat() / (totalItems - 1).toFloat()
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = CornerRadius(size.width / 2f, size.width / 2f)
            drawRoundRect(
                color = LcdTrackBg,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius,
            )
            drawRoundRect(
                color = LcdTrackBorder,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius,
                style = Stroke(width = 0.75.dp.toPx()),
            )
            val thumbHeight = (size.height * (6f / totalItems.coerceAtLeast(6))).coerceIn(22.dp.toPx(), size.height)
            val travel = (size.height - thumbHeight).coerceAtLeast(0f)
            val thumbTop = travel * fraction
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(LcdThumbTop, LcdThumbBottom)),
                topLeft = Offset(1.dp.toPx(), thumbTop + 1.dp.toPx()),
                size = Size((size.width - 2.dp.toPx()).coerceAtLeast(2f), (thumbHeight - 2.dp.toPx()).coerceAtLeast(8f)),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun LcdNavigationFooter(
    breadcrumb: String,
    selectedIndex: Int,
    totalItems: Int,
    isNowPlayingOpen: Boolean,
    multiplier: Int,
    isRotating: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 1.dp, color = LcdFooterBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(LcdFooterBg)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isNowPlayingOpen) "$breadcrumb • [modal]" else breadcrumb,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = LcdInkSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 9.5.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
                    .testTag("lcd_stack_breadcrumb"),
            )
            Text(
                text = when {
                    isRotating -> "SPIN ${multiplier}×"
                    isNowPlayingOpen -> "MODAL"
                    totalItems > 0 -> stringResource(R.string.status_item_count, selectedIndex + 1, totalItems)
                    else -> "0 / 0"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (isRotating || isNowPlayingOpen) LcdCobaltAccent else LcdInkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                ),
                modifier = Modifier.testTag("lcd_position_counter"),
            )
        }
    }
}
