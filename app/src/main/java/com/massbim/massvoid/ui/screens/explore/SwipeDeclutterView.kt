package com.massbim.massvoid.ui.screens.explore

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.LocaleFormatters
import com.massbim.massvoid.domain.WhitelistMatcher
import com.massbim.massvoid.domain.swiper.SwipeDeckItem
import com.massbim.massvoid.domain.swiper.SwipeDeckSortOrder
import com.massbim.massvoid.domain.swiper.SwipeDecision
import com.massbim.massvoid.domain.swiper.SwipeDeclutterSessionState
import com.massbim.massvoid.domain.swiper.SwipeSourceFilter
import com.massbim.massvoid.ui.theme.LocalReduceMotion
import com.massbim.massvoid.ui.theme.MassVoidTextStyles
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

@Composable
fun SwipeDeclutterScreen(
    session: SwipeDeclutterSessionState,
    onNavigateBack: () -> Unit,
    onDecision: (SwipeDecision) -> Unit,
    onUndo: () -> Unit,
    onResetSession: () -> Unit,
    onFilterChange: (SwipeSourceFilter) -> Unit,
    onSortChange: (SwipeDeckSortOrder) -> Unit,
    onProtectCurrentFolder: (SwipeDeckItem) -> Unit,
    onProcessTrashQueue: () -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onNavigateBack() }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showSortMenu by remember { mutableStateOf(false) }

    val markedCount = session.markedForTrashItems.size
    val markedSizeDisplay = LocaleFormatters.formatFileSizeDisplay(context, session.markedForTrashDiskBytes)

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1040.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("swiper_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.explore_results_back_desc),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.swiper_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${session.volumeLabel} • ${session.reviewedInFilteredCount}/${session.totalFilteredCount} ${stringResource(R.string.swiper_reviewed_suffix)}",
                        style = MassVoidTextStyles.CapacityCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("swiper_sort_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Sort,
                            contentDescription = stringResource(R.string.explore_sort_label),
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.swiper_sort_newest)) },
                            onClick = {
                                showSortMenu = false
                                onSortChange(SwipeDeckSortOrder.NEWEST_FIRST)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.swiper_sort_largest)) },
                            onClick = {
                                showSortMenu = false
                                onSortChange(SwipeDeckSortOrder.LARGEST_FIRST)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.swiper_sort_oldest)) },
                            onClick = {
                                showSortMenu = false
                                onSortChange(SwipeDeckSortOrder.OLDEST_FIRST)
                            },
                        )
                    }
                }

                IconButton(
                    onClick = onRescan,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("swiper_rescan_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.swiper_rescan_desc),
                    )
                }
            }

            // Progress bar
            val progressFraction = if (session.totalFilteredCount > 0) {
                (session.reviewedInFilteredCount.toFloat() / session.totalFilteredCount.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
            )

            // Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 8.dp),
            ) {
                item(key = "filter_all") {
                    FilterChip(
                        selected = session.activeFilter == SwipeSourceFilter.ALL_MEDIA,
                        onClick = { onFilterChange(SwipeSourceFilter.ALL_MEDIA) },
                        label = { Text(stringResource(R.string.swiper_filter_all)) },
                        modifier = Modifier.testTag("swiper_filter_all"),
                    )
                }
                item(key = "filter_camera") {
                    FilterChip(
                        selected = session.activeFilter == SwipeSourceFilter.CAMERA_PHOTOS,
                        onClick = { onFilterChange(SwipeSourceFilter.CAMERA_PHOTOS) },
                        label = { Text(stringResource(R.string.swiper_filter_camera)) },
                        modifier = Modifier.testTag("swiper_filter_camera"),
                    )
                }
                item(key = "filter_screenshots") {
                    FilterChip(
                        selected = session.activeFilter == SwipeSourceFilter.SCREENSHOTS,
                        onClick = { onFilterChange(SwipeSourceFilter.SCREENSHOTS) },
                        label = { Text(stringResource(R.string.swiper_filter_screenshots)) },
                        modifier = Modifier.testTag("swiper_filter_screenshots"),
                    )
                }
                item(key = "filter_messenger") {
                    FilterChip(
                        selected = session.activeFilter == SwipeSourceFilter.MESSENGER_MEDIA,
                        onClick = { onFilterChange(SwipeSourceFilter.MESSENGER_MEDIA) },
                        label = { Text(stringResource(R.string.swiper_filter_messenger)) },
                        modifier = Modifier.testTag("swiper_filter_messenger"),
                    )
                }
            }
        }

        // Adaptive Content Area
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 1040.dp)
                .padding(horizontal = 16.dp),
        ) {
            val isWideLayout = maxWidth >= 600.dp
            val activeItem = session.currentItem

            when {
                session.filteredDeck.isEmpty() -> {
                    SwiperEmptyDeckView(
                        hasAnyItemsInOtherFilter = session.allItems.isNotEmpty(),
                        onResetFilter = { onFilterChange(SwipeSourceFilter.ALL_MEDIA) },
                        onNavigateBack = onNavigateBack,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                session.isSessionComplete || activeItem == null -> {
                    SwiperCompletedView(
                        keptCount = session.keptCount,
                        markedCount = markedCount,
                        markedSizeDisplay = markedSizeDisplay,
                        canUndo = session.canUndo,
                        onUndo = onUndo,
                        onResetSession = onResetSession,
                        onProcessTrashQueue = onProcessTrashQueue,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                isWideLayout -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                SwipeCardDeckStack(
                                    currentItem = activeItem,
                                    nextItem = session.nextItem,
                                    onSwipeDecision = { decision ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDecision(decision)
                                    },
                                )
                            }
                            SwipeActionControlRow(
                                canUndo = session.canUndo,
                                onUndo = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUndo()
                                },
                                onTrash = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDecision(SwipeDecision.TRASH)
                                },
                                onSkip = { onDecision(SwipeDecision.SKIP) },
                                onKeep = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDecision(SwipeDecision.KEEP)
                                },
                            )
                        }

                        SwiperSideInspectorPanel(
                            item = activeItem,
                            keptCount = session.keptCount,
                            markedCount = markedCount,
                            markedSizeDisplay = markedSizeDisplay,
                            onProtectFolder = { onProtectCurrentFolder(activeItem) },
                            onProcessTrashQueue = onProcessTrashQueue,
                            modifier = Modifier
                                .weight(0.85f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Queue banner + quick whitelist
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Surface(
                                    color = if (markedCount > 0) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.swiper_queue_pill,
                                            markedCount,
                                            markedSizeDisplay,
                                        ),
                                        style = MassVoidTextStyles.CapacityCaption,
                                        color = if (markedCount > 0) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { onProtectCurrentFolder(activeItem) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("swiper_protect_folder_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = stringResource(R.string.swiper_protect_folder_short),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            SwipeCardDeckStack(
                                currentItem = activeItem,
                                nextItem = session.nextItem,
                                onSwipeDecision = { decision ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDecision(decision)
                                },
                            )
                        }

                        SwipeActionControlRow(
                            canUndo = session.canUndo,
                            onUndo = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUndo()
                            },
                            onTrash = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDecision(SwipeDecision.TRASH)
                            },
                            onSkip = { onDecision(SwipeDecision.SKIP) },
                            onKeep = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDecision(SwipeDecision.KEEP)
                            },
                        )

                        if (markedCount > 0) {
                            Button(
                                onClick = onProcessTrashQueue,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("swiper_process_trash_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestoreFromTrash,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.swiper_process_trash_cta,
                                        markedCount,
                                        markedSizeDisplay,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeCardDeckStack(
    currentItem: SwipeDeckItem,
    nextItem: SwipeDeckItem?,
    onSwipeDecision: (SwipeDecision) -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 112.dp.toPx() }
    val flyOutOffsetPx = with(density) { 460.dp.toPx() }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (nextItem != null) {
            SwipePhotoCardContent(
                item = nextItem,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 0.94f
                        scaleY = 0.94f
                        alpha = 0.65f
                    },
            )
        }

        key(currentItem.id) {
            val animOffsetX = remember { Animatable(0f) }
            val dragOffsetX = remember { mutableFloatStateOf(0f) }
            var isDragging by remember { mutableStateOf(false) }
            var settleJob by remember { mutableStateOf<Job?>(null) }
            val scope = rememberCoroutineScope()
            var isImageError by remember(currentItem.id) { mutableStateOf(false) }

            val readOffsetX = remember(animOffsetX, dragOffsetX) {
                { if (isDragging) dragOffsetX.floatValue else animOffsetX.value }
            }
            // Only recompose when crossing the decision threshold rather than every dragged pixel.
            val borderZone by remember(swipeThresholdPx) {
                derivedStateOf {
                    val fraction = readOffsetX() / swipeThresholdPx
                    when {
                        fraction > 0.35f -> 1
                        fraction < -0.35f -> -1
                        else -> 0
                    }
                }
            }
            val stampZone by remember(swipeThresholdPx) {
                derivedStateOf {
                    val fraction = readOffsetX() / swipeThresholdPx
                    when {
                        fraction > 0.2f -> 1
                        fraction < -0.2f -> -1
                        else -> 0
                    }
                }
            }

            Card(
                shape = MaterialTheme.shapes.extraLarge,
                border = BorderStroke(
                    width = 1.dp,
                    color = when (borderZone) {
                        1 -> MaterialTheme.colorScheme.secondary
                        -1 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val currentX = readOffsetX()
                        val dragFraction = (currentX / swipeThresholdPx).coerceIn(-1.2f, 1.2f)
                        translationX = currentX
                        rotationZ = if (reduceMotion) 0f else (dragFraction * 9f)
                    }
                    .pointerInput(currentItem.id) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                settleJob?.cancel()
                                dragOffsetX.floatValue = animOffsetX.value
                                isDragging = true
                            },
                            onDragEnd = {
                                val currentOffset = dragOffsetX.floatValue
                                isDragging = false
                                settleJob = scope.launch {
                                    animOffsetX.snapTo(currentOffset)
                                    when {
                                        currentOffset >= swipeThresholdPx -> {
                                            if (!reduceMotion) {
                                                animOffsetX.animateTo(
                                                    flyOutOffsetPx,
                                                    tween(durationMillis = 120, easing = FastOutLinearInEasing),
                                                )
                                            }
                                            onSwipeDecision(SwipeDecision.KEEP)
                                        }
                                        currentOffset <= -swipeThresholdPx -> {
                                            if (!reduceMotion) {
                                                animOffsetX.animateTo(
                                                    -flyOutOffsetPx,
                                                    tween(durationMillis = 120, easing = FastOutLinearInEasing),
                                                )
                                            }
                                            onSwipeDecision(SwipeDecision.TRASH)
                                        }
                                        else -> {
                                            animOffsetX.animateTo(
                                                0f,
                                                spring(stiffness = Spring.StiffnessMediumLow),
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                val currentOffset = dragOffsetX.floatValue
                                isDragging = false
                                settleJob = scope.launch {
                                    animOffsetX.snapTo(currentOffset)
                                    animOffsetX.animateTo(
                                        0f,
                                        spring(stiffness = Spring.StiffnessMediumLow),
                                    )
                                }
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                dragOffsetX.floatValue += dragAmount
                            },
                        )
                    }
                    .testTag("swiper_active_card"),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isImageError) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BrokenImage,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(R.string.explore_preview_image_error),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(currentItem.canonicalPath))
                                .build(),
                            contentDescription = currentItem.name,
                            contentScale = ContentScale.Fit,
                            onError = { isImageError = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        )
                    }

                    // Bottom gradient metadata overlay
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.78f),
                                    ),
                                ),
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = currentItem.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val dateText = remember(currentItem.lastModifiedEpochMs) {
                                    formatSwiperDate(currentItem.lastModifiedEpochMs)
                                }
                                Text(
                                    text = buildString {
                                        append(LocaleFormatters.formatFileSizeDisplay(context, currentItem.diskBytes))
                                        currentItem.resolutionLabel?.let { append(" • $it") }
                                        append(" • $dateText")
                                    },
                                    style = MassVoidTextStyles.CapacityCaption,
                                    color = Color.White.copy(alpha = 0.9f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = WhitelistMatcher.formatConcisePath(currentItem.parentFolderPath),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Directional Drag Stamp
                    if (stampZone != 0) {
                        val isKeep = stampZone > 0
                        Surface(
                            color = if (isKeep) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                2.dp,
                                if (isKeep) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier
                                .align(if (isKeep) Alignment.TopStart else Alignment.TopEnd)
                                .padding(20.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (isKeep) R.string.swiper_stamp_keep else R.string.swiper_stamp_trash,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isKeep) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipePhotoCardContent(
    item: SwipeDeckItem,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(File(item.canonicalPath))
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun SwipeActionControlRow(
    canUndo: Boolean,
    onUndo: () -> Unit,
    onTrash: () -> Unit,
    onSkip: () -> Unit,
    onKeep: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = onUndo,
            enabled = canUndo,
            modifier = Modifier
                .size(52.dp)
                .testTag("swiper_undo_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Undo,
                contentDescription = stringResource(R.string.swiper_action_undo),
            )
        }

        FilledIconButton(
            onClick = onTrash,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
            modifier = Modifier
                .size(60.dp)
                .testTag("swiper_trash_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.swiper_action_trash),
                modifier = Modifier.size(28.dp),
            )
        }

        FilledTonalIconButton(
            onClick = onSkip,
            modifier = Modifier
                .size(52.dp)
                .testTag("swiper_skip_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.SkipNext,
                contentDescription = stringResource(R.string.swiper_action_skip),
            )
        }

        FilledIconButton(
            onClick = onKeep,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier
                .size(60.dp)
                .testTag("swiper_keep_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = stringResource(R.string.swiper_action_keep),
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun SwiperSideInspectorPanel(
    item: SwipeDeckItem,
    keptCount: Int,
    markedCount: Int,
    markedSizeDisplay: String,
    onProtectFolder: () -> Unit,
    onProcessTrashQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.swiper_inspector_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${LocaleFormatters.formatFileSizeDisplay(context, item.diskBytes)} • ${item.resolutionLabel ?: "-"}",
                    style = MassVoidTextStyles.CapacityCaption,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = WhitelistMatcher.formatConcisePath(item.canonicalPath),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onProtectFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("swiper_side_protect_folder"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(text = stringResource(R.string.explore_preview_protect_folder))
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.swiper_session_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.swiper_summary_kept, keptCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = stringResource(R.string.swiper_queue_pill, markedCount, markedSizeDisplay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = stringResource(R.string.swiper_gesture_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (markedCount > 0) {
                    Button(
                        onClick = onProcessTrashQueue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("swiper_side_process_trash"),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.swiper_process_trash_cta,
                                markedCount,
                                markedSizeDisplay,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwiperCompletedView(
    keptCount: Int,
    markedCount: Int,
    markedSizeDisplay: String,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onResetSession: () -> Unit,
    onProcessTrashQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag("swiper_completed_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = stringResource(R.string.swiper_completed_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.swiper_completed_desc,
                        keptCount,
                        markedCount,
                        markedSizeDisplay,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (markedCount > 0) {
                    Button(
                        onClick = onProcessTrashQueue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("swiper_completed_process_trash"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestoreFromTrash,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(
                                R.string.swiper_process_trash_cta,
                                markedCount,
                                markedSizeDisplay,
                            ),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onUndo,
                        enabled = canUndo,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("swiper_completed_undo"),
                    ) {
                        Text(text = stringResource(R.string.swiper_action_undo))
                    }
                    FilledTonalButton(
                        onClick = onResetSession,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("swiper_completed_reset"),
                    ) {
                        Text(text = stringResource(R.string.swiper_action_reset))
                    }
                }
            }
        }
    }
}

@Composable
private fun SwiperEmptyDeckView(
    hasAnyItemsInOtherFilter: Boolean,
    onResetFilter: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .testTag("swiper_empty_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = stringResource(R.string.swiper_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.swiper_empty_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasAnyItemsInOtherFilter) {
                    Button(
                        onClick = onResetFilter,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.explore_reset_filter))
                    }
                } else {
                    OutlinedButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(text = stringResource(R.string.explore_results_back_desc))
                    }
                }
            }
        }
    }
}

private fun formatSwiperDate(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    val pattern = DateFormat.getBestDateTimePattern(
        LocaleFormatters.DISPLAY_LOCALE,
        "dd MMM yyyy",
    )
    return SimpleDateFormat(pattern, LocaleFormatters.DISPLAY_LOCALE).format(Date(epochMs))
}
