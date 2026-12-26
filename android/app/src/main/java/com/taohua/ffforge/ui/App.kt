package com.taohua.ffforge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.taohua.ffforge.core.AppLanguage
import com.taohua.ffforge.core.AppState
import com.taohua.ffforge.core.CompressManager
import com.taohua.ffforge.core.FileKind
import com.taohua.ffforge.core.ItemStatus
import com.taohua.ffforge.core.Level
import com.taohua.ffforge.core.OutputStore
import com.taohua.ffforge.core.QueueItem
import com.taohua.ffforge.core.ThemeMode
import com.taohua.ffforge.core.formatSize
import com.taohua.ffforge.core.mimeOf
import com.taohua.ffforge.core.savingPercent
import kotlinx.coroutines.launch

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ZH }

private fun tr(language: AppLanguage, zh: String, en: String): String =
    if (language == AppLanguage.EN) en else zh

@Composable
fun App(
    manager: CompressManager,
    themeMode: ThemeMode,
    onCycleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
) {
    val state by manager.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val colors = ForgeTheme.colors

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) manager.addUris(uris)
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        manager.start(context)
    }

    LaunchedEffect(manager) {
        manager.events.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun openItem(item: QueueItem) {
        val uri = item.resultUri ?: return
        val mime = if (item.resultIsOriginal) {
            context.contentResolver.getType(uri) ?: mimeOf(item.name)
        } else {
            mimeOf(item.resultName)
        }
        val error = OutputStore.open(context, uri, mime)
        if (error != null) {
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(error)
            }
        }
    }

    val launchPicker = {
        if (!state.isRunning) picker.launch(arrayOf("*/*"))
    }

    val startWithPermission = {
        val needsPermission = Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            manager.start(context)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .drawBehind {
                val center = Offset(size.width / 2f, -30.dp.toPx())
                val radius = 540.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.glow, Color.Transparent),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(12.dp),
                        containerColor = colors.ink,
                        contentColor = if (colors.isDark) {
                            colors.bg
                        } else {
                            Color.White
                        },
                    )
                }
            },
            bottomBar = {
                BottomBar(
                    state = state,
                    onPrimary = {
                        when {
                            state.isRunning -> manager.requestCancel()
                            state.items.isEmpty() -> launchPicker()
                            else -> startWithPermission()
                        }
                    },
                    onClear = { manager.clear() },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = 10.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Header(
                    version = state.ffmpegVersion,
                    themeMode = themeMode,
                    onCycleTheme = onCycleTheme,
                    onToggleLanguage = onToggleLanguage,
                )
                Dropzone(
                    enabled = !state.isRunning,
                    onClick = launchPicker,
                )
                LevelSelector(
                    selected = state.level,
                    enabled = !state.isRunning,
                    onSelect = { manager.setLevel(it) },
                )
                QueueSection(
                    items = state.items,
                    isRunning = state.isRunning,
                    onRemove = { manager.remove(it) },
                    onOpen = { openItem(it) },
                )
            }
        }
    }
}

@Composable
private fun Header(
    version: String,
    themeMode: ThemeMode,
    onCycleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.accent,
                            if (colors.isDark) {
                                Color(0xFFB9481B)
                            } else {
                                Color(0xFF8F3410)
                            },
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "F",
                color = colors.accentInk,
                fontSize = 23.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "FFForge",
                style = ForgeThemeTypography.brand,
                color = colors.ink,
            )
            Text(
                text = tr(
                    language,
                    "本地压缩 · 视频 / 图片 / 音频 / PPT",
                    "Compress locally · Video / Image / Audio / PPT",
                ),
                fontSize = 11.5.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                HeaderChip(
                    text = when (themeMode) {
                        ThemeMode.AUTO -> tr(language, "自动", "Auto")
                        ThemeMode.LIGHT -> tr(language, "浅色", "Light")
                        ThemeMode.DARK -> tr(language, "深色", "Dark")
                    },
                    onClick = onCycleTheme,
                )
                HeaderChip(
                    text = if (language == AppLanguage.EN) "中文" else "EN",
                    onClick = onToggleLanguage,
                )
            }
        }
        val chipText = if (version.isBlank()) {
            tr(language, "内置 FFmpeg", "Built-in FFmpeg")
        } else {
            "FFmpeg $version"
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.panel)
                .border(1.dp, colors.line, RoundedCornerShape(999.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (colors.isDark) {
                            Color(0xFF5FD08A)
                        } else {
                            Color(0xFF1E7A46)
                        },
                    ),
            )
            Text(
                text = chipText,
                fontFamily = ForgeTheme.mono,
                fontSize = 10.sp,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 128.dp),
            )
        }
    }
}

@Composable
private fun HeaderChip(
    text: String,
    onClick: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(colors.panelSoft)
            .border(1.dp, colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = colors.muted,
        )
    }
}

private object ForgeThemeTypography {
    val brand = androidx.compose.ui.text.TextStyle(
        fontSize = 23.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
    )
}

@Composable
private fun Dropzone(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val shape = RoundedCornerShape(16.dp)
    val alpha = if (enabled) 1f else 0.55f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = alpha))
            .drawBehind {
                val inset = 1.dp.toPx()
                drawRoundRect(
                    color = colors.lineStrong,
                    topLeft = Offset(inset, inset),
                    size = Size(
                        size.width - inset * 2,
                        size.height - inset * 2,
                    ),
                    cornerRadius = CornerRadius(15.dp.toPx()),
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(9.dp.toPx(), 7.dp.toPx()),
                            0f,
                        ),
                    ),
                )
            }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft.copy(alpha = alpha)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = colors.accent.copy(alpha = alpha),
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = tr(language, "添加文件", "Add files"),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.ink.copy(alpha = alpha),
            )
            Text(
                text = tr(
                    language,
                    "支持视频、图片、音频、PPTX，可一次多选",
                    "Supports video, images, audio and PPTX; pick multiple at once",
                ),
                fontSize = 12.sp,
                color = colors.muted.copy(alpha = alpha),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LevelSelector(
    selected: Level,
    enabled: Boolean,
    onSelect: (Level) -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(language, "压缩强度", "Compression level"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.muted,
                letterSpacing = 0.3.sp,
                    modifier = Modifier.weight(1f),
            )
            if (enabled) {
                Text(
                    text = tr(
                        language,
                        "作用于队列中的全部文件",
                        "Applies to all files in the queue",
                    ),
                    fontSize = 11.sp,
                    color = colors.muted.copy(alpha = 0.8f),
                )
            } else {
                Text(
                    text = tr(
                        language,
                        "压缩中不可更改",
                        "Locked while compressing",
                    ),
                    fontSize = 11.sp,
                    color = colors.muted.copy(alpha = 0.8f),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.panelSoft)
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Level.entries.forEach { level ->
                val isSelected = level == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (isSelected) {
                                colors.accent.copy(alpha = if (enabled) 1f else 0.6f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(level) },
                        )
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = remember(language) { level.label },
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                        color = if (isSelected) {
                            colors.accentInk.copy(
                                alpha = if (enabled) 1f else 0.7f,
                            )
                        } else {
                            colors.ink.copy(
                                alpha = if (enabled) 0.8f else 0.45f,
                            )
                        },
                    )
                }
            }
        }
        Text(
            text = remember(language) { selected.desc },
            fontSize = 12.sp,
            color = colors.muted,
        )
    }
}

@Composable
private fun QueueSection(
    items: List<QueueItem>,
    isRunning: Boolean,
    onRemove: (String) -> Unit,
    onOpen: (QueueItem) -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(language, "文件队列", "File queue"),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.muted,
                letterSpacing = 0.3.sp,
                modifier = Modifier.weight(1f),
            )
            if (items.isNotEmpty()) {
                Text(
                    text = if (items.size == 1) {
                        tr(language, "1 个文件", "1 file")
                    } else {
                        tr(language, "${items.size} 个文件", "${items.size} files")
                    },
                    fontFamily = ForgeTheme.mono,
                    fontSize = 11.sp,
                    color = colors.muted,
                )
            }
        }
        if (items.isEmpty()) {
            EmptyQueue()
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { item ->
                    key(item.id) {
                        QueueCard(
                            item = item,
                            isRunning = isRunning,
                            onRemove = { onRemove(item.id) },
                            onOpen = { onOpen(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyQueue() {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = 0.7f))
            .border(1.dp, colors.line, shape)
            .padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = tr(language, "还没有文件", "No files yet"),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = colors.ink,
        )
        Text(
            text = tr(
                language,
                "点击上方「添加文件」选择要压缩的文件。\n所有处理都在本机完成，文件不会上传。",
                "Tap \"Add files\" above to choose files to compress.\nEverything runs on this device — files are never uploaded.",
            ),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun QueueCard(
    item: QueueItem,
    isRunning: Boolean,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val shape = RoundedCornerShape(16.dp)
    val unsupported = item.kind == FileKind.UNSUPPORTED ||
        item.invalidMessage.isNotEmpty()
    val borderColor = when {
        unsupported -> colors.warn.copy(alpha = 0.35f)
        item.status == ItemStatus.DONE || item.status == ItemStatus.KEPT ->
            colors.success.copy(alpha = 0.35f)
        item.status == ItemStatus.FAILED -> colors.danger.copy(alpha = 0.35f)
        item.status == ItemStatus.RUNNING -> colors.accent.copy(alpha = 0.4f)
        else -> colors.line
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, borderColor, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KindBadge(item.kind)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (item.size > 0) {
                        formatSize(item.size)
                    } else {
                        tr(language, "大小未知", "Unknown size")
                    },
                    fontFamily = ForgeTheme.mono,
                    fontSize = 11.sp,
                    color = colors.muted,
                )
            }
            if (!isRunning) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr(
                            language,
                            "移除 ${item.name}",
                            "Remove ${item.name}",
                        ),
                        tint = colors.muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        when {
            unsupported -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.warn,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = item.invalidMessage.ifBlank {
                            tr(language, "暂不支持此文件", "Unsupported file")
                        },
                        fontSize = 12.sp,
                        color = colors.warn,
                    )
                }
            }
            item.status == ItemStatus.RUNNING -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.stage.ifBlank {
                                tr(language, "压缩中", "Compressing")
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.accent,
                            modifier = Modifier.weight(1f),
                        )
                        if (item.progress != null) {
                            Text(
                                text = "${(item.progress * 100).toInt()}%",
                                fontFamily = ForgeTheme.mono,
                                fontSize = 11.sp,
                                color = colors.accent,
                            )
                        }
                    }
                    ForgeProgressBar(progress = item.progress)
                }
            }
            item.status == ItemStatus.DONE -> {
                DoneDetails(item = item, onOpen = onOpen)
            }
            item.status == ItemStatus.KEPT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = item.resultMessage.ifBlank {
                            tr(
                                language,
                                "已接近最优，保留原文件",
                                "Already near optimal — original kept",
                            )
                        },
                        fontSize = 12.sp,
                        color = colors.muted,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.resultUri != null) {
                        SmallActionButton(
                            text = tr(language, "打开原件", "Open original"),
                            onClick = onOpen,
                        )
                    }
                }
            }
            item.status == ItemStatus.FAILED -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.danger,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = item.resultMessage.ifBlank {
                            tr(language, "处理失败", "Processing failed")
                        },
                        fontSize = 12.sp,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            else -> {
                Text(
                    text = tr(language, "等待压缩", "Waiting"),
                    fontSize = 12.sp,
                    color = colors.muted,
                )
            }
        }
    }
}

@Composable
private fun DoneDetails(
    item: QueueItem,
    onOpen: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val saved = (item.resultBefore - item.resultAfter).coerceAtLeast(0L)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = item.resultMessage.ifBlank {
                    tr(language, "压缩完成", "Compression complete")
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.success,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = tr(language, "节省 ", "Saved ") +
                    "${formatSize(saved)} " +
                    "(${savingPercent(saved, item.resultBefore)}%)",
                fontFamily = ForgeTheme.mono,
                fontSize = 11.sp,
                color = colors.success,
                modifier = Modifier.weight(1f),
            )
            if (item.resultUri != null) {
                SmallActionButton(
                    text = tr(language, "打开", "Open"),
                    onClick = onOpen,
                )
            }
        }
        Text(
            text = tr(
                language,
                "已保存到 下载/FFForge/${item.resultName}",
                "Saved to Downloads/FFForge/${item.resultName}",
            ),
            fontSize = 11.sp,
            color = colors.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KindBadge(kind: FileKind) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val label = remember(language) { kind.label }
    val unsupported = kind == FileKind.UNSUPPORTED
    val textColor = if (unsupported) colors.warn else colors.accent
    val bg = if (unsupported) colors.warnSoft else colors.accentSoft
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontFamily = ForgeTheme.mono,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}

@Composable
private fun SmallActionButton(
    text: String,
    onClick: () -> Unit,
) {
    val colors = ForgeTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.accentSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.accent,
        )
    }
}

@Composable
private fun ForgeProgressBar(progress: Float?) {
    val colors = ForgeTheme.colors
    val modifier = Modifier
        .fillMaxWidth()
        .height(4.dp)
        .clip(RoundedCornerShape(999.dp))
    if (progress == null) {
        LinearProgressIndicator(
            modifier = modifier,
            color = colors.accent,
            trackColor = colors.panelSoft,
        )
    } else {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = modifier,
            color = colors.accent,
            trackColor = colors.panelSoft,
        )
    }
}

@Composable
private fun BottomBar(
    state: AppState,
    onPrimary: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = ForgeTheme.colors
    val language = LocalAppLanguage.current
    val items = state.items
    val totalSize = items.sumOf { it.size }
    val done = items.filter { it.status == ItemStatus.DONE }
    val savedBefore = done.sumOf { it.resultBefore }
    val savedAfter = done.sumOf { it.resultAfter }
    val saved = (savedBefore - savedAfter).coerceAtLeast(0L)
    val keptCount = items.count { it.status == ItemStatus.KEPT }
    val remaining = items.count {
        it.status == ItemStatus.RUNNING || it.isRunnable
    }
    val hasRunnable = items.any { it.isRunnable }
    val allBlocked = items.isNotEmpty() &&
        items.all { it.kind == FileKind.UNSUPPORTED || it.invalidMessage.isNotEmpty() }
    val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.line, shape)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val countLabel = if (items.size == 1) {
                    tr(language, "1 个文件", "1 file")
                } else {
                    tr(language, "${items.size} 个文件", "${items.size} files")
                }
                Text(
                    text = tr(
                        language,
                        "共 $countLabel · 总大小 ${formatSize(totalSize)}",
                        "$countLabel · Total ${formatSize(totalSize)}",
                    ),
                    fontSize = 12.sp,
                    color = colors.muted,
                )
                val secondary = when {
                    state.isRunning -> tr(
                        language,
                        "正在压缩 · 剩余 $remaining 个",
                        "Compressing · $remaining remaining",
                    )
                    saved > 0 -> tr(language, "已节省 ", "Saved ") +
                        "${formatSize(saved)} " +
                        "(${savingPercent(saved, savedBefore)}%)"
                    allBlocked -> tr(
                        language,
                        "请移除不支持的文件",
                        "Remove unsupported files",
                    )
                    keptCount > 0 && keptCount == items.size -> tr(
                        language,
                        "文件已接近最优，已保留原文件",
                        "Files are near optimal — originals kept",
                    )
                    else -> tr(
                        language,
                        "本地处理，不上传",
                        "Processed locally — nothing uploaded",
                    )
                }
                val secondaryColor = when {
                    state.isRunning -> colors.accent
                    saved > 0 -> colors.success
                    else -> colors.muted
                }
                Text(
                    text = secondary,
                    fontFamily = if (saved > 0 && !state.isRunning) {
                        ForgeTheme.mono
                    } else {
                        PlexSans
                    },
                    fontSize = 12.sp,
                    fontWeight = if (state.isRunning || saved > 0) {
                        FontWeight.Medium
                    } else {
                        FontWeight.Normal
                    },
                    color = secondaryColor,
                )
            }
            if (!state.isRunning && items.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onClear)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr(language, "清空", "Clear"),
                        fontSize = 13.sp,
                        color = colors.muted,
                    )
                }
            }
        }
        val primaryEnabled = when {
            state.isRunning -> true
            items.isEmpty() -> true
            else -> hasRunnable
        }
        val primaryLabel = when {
            state.isRunning -> tr(language, "取消压缩", "Cancel")
            items.isEmpty() -> tr(language, "添加文件", "Add files")
            else -> tr(language, "开始压缩", "Start")
        }
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(13.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            border = if (state.isRunning) {
                BorderStroke(1.dp, colors.line)
            } else {
                null
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isRunning) {
                    colors.panelSoft
                } else {
                    colors.accent
                },
                contentColor = if (state.isRunning) {
                    colors.ink
                } else {
                    colors.accentInk
                },
                disabledContainerColor = colors.panelSoft,
                disabledContentColor = colors.muted.copy(alpha = 0.6f),
            ),
        ) {
            Icon(
                imageVector = when {
                    state.isRunning -> Icons.Filled.Close
                    items.isEmpty() -> Icons.Filled.Add
                    else -> Icons.Filled.PlayArrow
                },
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = primaryLabel,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
