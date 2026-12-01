package io.github.aedev.flow.ui.tv.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.SubscriptionFeedRepository
import io.github.aedev.flow.ui.screens.home.HomeViewModel
import io.github.aedev.flow.ui.tv.focus.ProvideTvRowPivot
import io.github.aedev.flow.ui.tv.theme.LocalTvDimens
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import io.github.aedev.flow.utils.formatDuration
import io.github.aedev.flow.utils.formatViewCount
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A video with how far it was watched, 0..1, for the Continue watching row. */
data class TvResumeItem(
    val video: Video,
    val progress: Float,
)

/** The rows TV Home shows under the recommendations: subscription uploads and unfinished videos. */
@HiltViewModel
class TvBrowseRowsViewModel
    @Inject
    constructor(
        subscriptionFeed: SubscriptionFeedRepository,
        history: ViewHistory,
    ) : ViewModel() {
        val subscriptions: StateFlow<List<Video>> =
            subscriptionFeed
                .observeFeed()
                .map { videos -> latestSubscriptionUploads(videos) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

        val continueWatching: StateFlow<List<TvResumeItem>> =
            history
                .observeRecentVideoHistory(HISTORY_READ, includeShorts = false)
                .map { entries ->
                    entries
                        .filter { !it.isLocal && !it.isMusic && it.progressPercentage in RESUME_MIN_PERCENT..RESUME_MAX_PERCENT }
                        .take(ROW_MAX)
                        .map { entry ->
                            TvResumeItem(
                                video =
                                    Video(
                                        id = entry.videoId,
                                        title = entry.title,
                                        channelName = entry.channelName,
                                        channelId = entry.channelId,
                                        thumbnailUrl = entry.thumbnailUrl,
                                        duration = (entry.duration / 1000L).toInt(),
                                        viewCount = 0L,
                                        uploadDate = "",
                                    ),
                                progress = entry.progressPercentage / 100f,
                            )
                        }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val HISTORY_READ = 60
            const val RESUME_MIN_PERCENT = 3f
            const val RESUME_MAX_PERCENT = 95f
        }
    }

internal const val ROW_MAX = 30

/** The newest regular uploads from followed channels, newest first. */
internal fun latestSubscriptionUploads(videos: List<Video>): List<Video> =
    videos
        .filter { !it.isShort && it.id.isNotBlank() }
        .sortedByDescending { it.timestamp }
        .distinctBy { it.id }
        .take(ROW_MAX)

/**
 * TV Home laid out like a ten-foot video app: the highlighted video fills a preview banner across the
 * top, and under it rows scroll sideways (Recommended, from Subscriptions, Continue watching). The
 * Recommended row is Home's own feed, so a signed-in account's YouTube picks lead it.
 */
@Composable
fun TvBrowseHomeScreen(
    viewModel: HomeViewModel,
    onVideoClick: (Video) -> Unit,
    modifier: Modifier = Modifier,
    rows: TvBrowseRowsViewModel = hiltViewModel(),
    settings: TvHomeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val dimens = LocalTvDimens.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val feedEnabled by settings.feedEnabled.collectAsStateWithLifecycle()
    val subscriptions by rows.subscriptions.collectAsStateWithLifecycle()
    val continueWatching by rows.continueWatching.collectAsStateWithLifecycle()
    var highlighted by remember { mutableStateOf<Video?>(null) }
    var focusedFirst by rememberSaveable { mutableStateOf(false) }
    val firstCard = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showRow: (Int) -> Unit = { row ->
        if (listState.firstVisibleItemIndex != row || listState.firstVisibleItemScrollOffset != 0) {
            scope.launch { listState.animateScrollToItem(row) }
        }
    }

    LaunchedEffect(viewModel) { viewModel.initialize(context.applicationContext) }
    LifecycleStartEffect(viewModel, feedEnabled) {
        if (feedEnabled) viewModel.onHomeVisible() else viewModel.onHomeHidden()
        onStopOrDispose { viewModel.onHomeHidden() }
    }
    // A refresh that was held back so the grid would not jump is shown right away: rows don't jump.
    LaunchedEffect(uiState.pendingFeed) { if (uiState.pendingFeed != null) viewModel.showNewVideos() }

    val recommended = if (feedEnabled) uiState.videos.filterNot { it.isShort } else emptyList()
    val hero = highlighted ?: recommended.firstOrNull() ?: subscriptions.firstOrNull()
    // Row positions in the list, in the order they are added below.
    val continueRow = if (recommended.isNotEmpty()) 1 else 0
    val subscriptionsRow = continueRow + if (continueWatching.isNotEmpty()) 1 else 0

    LaunchedEffect(recommended.isNotEmpty(), subscriptions.isNotEmpty()) {
        if (!focusedFirst && (recommended.isNotEmpty() || subscriptions.isNotEmpty())) {
            focusedFirst = runCatching { firstCard.requestFocus() }.isSuccess
        }
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TvHeroBanner(
            video = hero,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(HERO_HEIGHT),
        )
        if (recommended.isEmpty() && subscriptions.isEmpty() && continueWatching.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (uiState.isLoading || uiState.videos.isEmpty() && uiState.error == null) {
                    CircularProgressIndicator()
                } else {
                    Text(
                        text = uiState.error ?: stringResource(R.string.tv_home_empty),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@Column
        }
        // Rows keep their own sideways pivot; the column itself moves a whole row (title and all) into
        // place when the remote enters it, rather than just far enough to show the focused card.
        CompositionLocalProvider(LocalBringIntoViewSpec provides NoVerticalBringIntoView) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = LIST_BOTTOM_ROOM),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP),
            ) {
                var firstRowAssigned = false
                fun takeFirst(): FocusRequester? = if (firstRowAssigned) null else firstCard.also { firstRowAssigned = true }

                if (recommended.isNotEmpty()) {
                    val requester = takeFirst()
                    item(key = "row_recommended") {
                        TvVideoRow(
                            title = stringResource(R.string.tv_row_recommended),
                            videos = recommended,
                            firstFocus = requester,
                            onFocused = { index, video ->
                                highlighted = video
                                showRow(0)
                                viewModel.onHomeViewportChanged(index + LOAD_AHEAD)
                            },
                            onClick = onVideoClick,
                        )
                    }
                }
                if (continueWatching.isNotEmpty()) {
                    val requester = takeFirst()
                    item(key = "row_continue") {
                        TvVideoRow(
                            title = stringResource(R.string.tv_row_continue_watching),
                            videos = continueWatching.map { it.video },
                            progress = continueWatching.associate { it.video.id to it.progress },
                            firstFocus = requester,
                            onFocused = { _, video ->
                                highlighted = video
                                showRow(continueRow)
                            },
                            onClick = onVideoClick,
                        )
                    }
                }
                if (subscriptions.isNotEmpty()) {
                    val requester = takeFirst()
                    item(key = "row_subscriptions") {
                        TvVideoRow(
                            title = stringResource(R.string.tv_row_subscriptions),
                            videos = subscriptions,
                            firstFocus = requester,
                            onFocused = { _, video ->
                                highlighted = video
                                showRow(subscriptionsRow)
                            },
                            onClick = onVideoClick,
                        )
                    }
                }
            }
        }
    }
}

/** The preview banner: the highlighted video's art on the right, fading into the page, its details on the left. */
@Composable
private fun TvHeroBanner(
    video: Video?,
    modifier: Modifier = Modifier,
) {
    val dimens = LocalTvDimens.current
    val background = MaterialTheme.colorScheme.background
    Box(modifier = modifier) {
        if (video != null) {
            TvThumbnail(
                video = video,
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(HERO_ART_FRACTION)
                        .align(Alignment.CenterEnd)
                        .drawWithContent {
                            drawContent()
                            // Fade the art into the page on its left and bottom edges, so the text sits on the page colour.
                            drawRect(Brush.horizontalGradient(0f to background, 0.45f to background.copy(alpha = 0f)))
                            drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to background))
                        },
            )
            Column(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(HERO_TEXT_FRACTION)
                        .padding(start = dimens.overscanHorizontal, top = dimens.overscanVertical),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (video.channelName.isNotBlank()) {
                    Text(
                        text = video.channelName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                }
                val meta = videoMeta(video)
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun videoMeta(video: Video): String =
    listOfNotNull(
        video.viewCount.takeIf { it > 0 }?.let { stringResource(R.string.tv_views_count, formatViewCount(it)) },
        video.uploadDate.takeIf { it.isNotBlank() },
    ).joinToString(" • ")

/** One titled row of cards that scrolls sideways; [onFocused] reports which card the remote is on. */
@Composable
private fun TvVideoRow(
    title: String,
    videos: List<Video>,
    onFocused: (index: Int, video: Video) -> Unit,
    onClick: (Video) -> Unit,
    firstFocus: FocusRequester?,
    progress: Map<String, Float> = emptyMap(),
) {
    val dimens = LocalTvDimens.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = dimens.overscanHorizontal),
        )
        ProvideTvRowPivot {
        LazyRow(
            contentPadding = PaddingValues(horizontal = dimens.overscanHorizontal, vertical = CARD_FOCUS_ROOM),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            itemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
                TvVideoCard(
                    video = video,
                    progress = progress[video.id],
                    onFocused = { onFocused(index, video) },
                    onClick = { onClick(video) },
                    modifier = if (index == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        }
    }
}

/**
 * A video's art: its own thumbnail, then the 16:9 HD frame, then the always-present standard frame,
 * moving on whenever one fails, so a card is never left blank.
 */
@Composable
private fun TvThumbnail(
    video: Video,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val candidates =
        remember(video.id, video.thumbnailUrl) {
            listOf(
                video.thumbnailUrl,
                ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(video.id),
                ThumbnailUrlResolver.buildFallbackYoutubeThumbnail(video.id),
            ).filter { it.isNotBlank() }.distinct()
        }
    var attempt by remember(candidates) { mutableStateOf(0) }
    AsyncImage(
        model = candidates.getOrNull(attempt),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        onError = { if (attempt < candidates.lastIndex) attempt++ },
        modifier = modifier,
    )
}

/** Leaves vertical scrolling to [TvBrowseHomeScreen], which moves whole rows. */
private object NoVerticalBringIntoView : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

/** A 16:9 card that grows and gains an outline while the remote is on it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TvVideoCard(
    video: Video,
    progress: Float?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(if (focused) FOCUS_SCALE else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "cardScale")
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier =
            modifier
                .width(CARD_WIDTH)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }.clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = if (focused) BorderStroke(FOCUS_BORDER, MaterialTheme.colorScheme.onBackground) else null,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            Box {
                TvThumbnail(
                    video = video,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize().clip(shape),
                )
                if (video.duration > 0 && !video.isLive) {
                    Surface(
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.8f),
                        contentColor = Color.White,
                        shape = MaterialTheme.shapes.extraSmall,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Text(
                            text = formatDuration(video.duration),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (video.isLive) {
                    Surface(
                        color = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        shape = MaterialTheme.shapes.extraSmall,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tv_live_badge),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        drawStopIndicator = {},
                        gapSize = 0.dp,
                    )
                }
            }
        }
        Text(
            text = video.title,
            style = MaterialTheme.typography.titleSmall,
            color = if (focused) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (focused && video.channelName.isNotBlank()) {
            Text(
                text = video.channelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private val HERO_HEIGHT = 220.dp
private const val HERO_ART_FRACTION = 0.68f
private const val HERO_TEXT_FRACTION = 0.48f
private val ROW_GAP = 8.dp
private val LIST_BOTTOM_ROOM = 120.dp
private val CARD_WIDTH = 236.dp
private val CARD_GAP = 20.dp
private val CARD_FOCUS_ROOM = 16.dp
private val FOCUS_BORDER = 3.dp
private const val FOCUS_SCALE = 1.06f

/** How far past the focused card Home keeps the feed loaded, so the row never runs dry under the remote. */
private const val LOAD_AHEAD = 6
