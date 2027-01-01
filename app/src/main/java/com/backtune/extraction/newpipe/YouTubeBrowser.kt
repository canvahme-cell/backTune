package com.backtune.extraction.newpipe

import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.core.DispatcherProvider
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ContentKind { VIDEO, CHANNEL, PLAYLIST }

/** One row in search results, channel pages, trending or feeds. */
data class BrowseItem(
    val kind: ContentKind,
    val title: String,
    val author: String,
    val url: String,
    val thumbnailUrl: String?,
    val durationMs: Long = 0L,
    /** Views for videos, subscribers for channels, video count for playlists. */
    val count: Long = -1L,
    val uploadedText: String? = null,
    val isLive: Boolean = false,
)

/** Opaque continuation for "load more". */
class PageToken internal constructor(
    internal val page: Page,
    internal val handler: Any,
)

data class BrowsePage(
    val items: List<BrowseItem>,
    val next: PageToken?,
    /** "Did you mean" correction from search, if any. */
    val correctedQuery: String? = null,
)

enum class SearchFilter(val contentFilter: String) {
    ALL("all"),
    SONGS("music_songs"),
    VIDEOS("videos"),
    CHANNELS("channels"),
    PLAYLISTS("playlists"),
}

data class ChannelDetails(
    val channelId: String,
    val name: String,
    val url: String,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val subscriberCount: Long,
    val description: String,
    val videos: BrowsePage,
)

data class KioskSummary(val id: String)

/**
 * YouTube browsing through NewPipe Extractor: search with filters and paging,
 * suggestions, channel pages and trending charts. No account needed.
 */
@Singleton
class YouTubeBrowser @Inject constructor(
    private val core: NewPipeStreamExtractor,
    private val dispatchers: DispatcherProvider,
) {
    private val yt get() = ServiceList.YouTube

    suspend fun search(query: String, filter: SearchFilter): AppResult<BrowsePage> = call {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter.contentFilter), "")
        val info = SearchInfo.getInfo(yt, handler)
        BrowsePage(
            items = info.relatedItems.mapNotNull(::toBrowseItem),
            next = info.nextPage.takeIf(Page::isValid)?.let { PageToken(it, handler) },
            correctedQuery = info.searchSuggestion?.takeIf { it.isNotBlank() && info.isCorrectedSearch },
        )
    }

    suspend fun more(token: PageToken): AppResult<BrowsePage> = call {
        val page = when (val h = token.handler) {
            is SearchQueryHandler -> SearchInfo.getMoreItems(yt, h, token.page)
                .let { it.items.mapNotNull(::toBrowseItem) to it.nextPage }
            is ChannelTabHandle -> ChannelTabInfo.getMoreItems(yt, h.handler, token.page)
                .let { it.items.mapNotNull(::toBrowseItem) to it.nextPage }
            is KioskHandle -> KioskInfo.getMoreItems(yt, h.url, token.page)
                .let { it.items.mapNotNull(::toBrowseItem) to it.nextPage }
            else -> emptyList<BrowseItem>() to null
        }
        BrowsePage(
            items = page.first,
            next = page.second?.takeIf(Page::isValid)?.let { PageToken(it, token.handler) },
        )
    }

    suspend fun suggestions(query: String): List<String> =
        (call { yt.suggestionExtractor.suggestionList(query).take(8) } as? AppResult.Success)?.value
            ?: emptyList()

    suspend fun channel(url: String): AppResult<ChannelDetails> = call {
        val info = ChannelInfo.getInfo(yt, url)
        val videosTab = info.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
            ?: info.tabs.firstOrNull()
        val videos = if (videosTab != null) {
            val tab = ChannelTabInfo.getInfo(yt, videosTab)
            BrowsePage(
                items = tab.relatedItems.mapNotNull(::toBrowseItem),
                next = tab.nextPage.takeIf(Page::isValid)?.let { PageToken(it, ChannelTabHandle(videosTab)) },
            )
        } else {
            BrowsePage(emptyList(), null)
        }
        ChannelDetails(
            channelId = info.id,
            name = info.name.orEmpty(),
            url = info.url,
            avatarUrl = info.avatars.best(),
            bannerUrl = info.banners.best(),
            subscriberCount = info.subscriberCount,
            description = info.description.orEmpty(),
            videos = videos,
        )
    }

    /** Available trending/charts lists for the current region. */
    suspend fun kiosks(): List<KioskSummary> =
        (call { yt.kioskList.availableKiosks.map(::KioskSummary) } as? AppResult.Success)?.value
            ?: emptyList()

    suspend fun kiosk(id: String): AppResult<BrowsePage> = call {
        val extractor = yt.kioskList.getExtractorById(id, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        BrowsePage(
            items = info.relatedItems.mapNotNull(::toBrowseItem),
            next = info.nextPage.takeIf(Page::isValid)?.let { PageToken(it, KioskHandle(info.url)) },
        )
    }

    private class ChannelTabHandle(val handler: ListLinkHandler)
    private class KioskHandle(val url: String)

    private suspend fun <T> call(block: () -> T): AppResult<T> = try {
        AppResult.Success(
            withContext(dispatchers.io) {
                core.ensureInitialized()
                block()
            }
        )
    } catch (e: IOException) {
        AppResult.Failure(AppError(AppErrorKind.NETWORK, "Network error", e))
    } catch (e: Exception) {
        AppResult.Failure(AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e))
    }

    private fun List<Image>.best(): String? = maxByOrNull { it.height }?.url ?: firstOrNull()?.url

    private fun toBrowseItem(item: InfoItem): BrowseItem? {
        val url = item.url?.takeIf { it.isNotBlank() } ?: return null
        val thumb = item.thumbnails.best()
        return when (item) {
            is StreamInfoItem -> if (item.isShortFormContent) null else BrowseItem(
                kind = ContentKind.VIDEO,
                title = item.name.orEmpty(),
                author = item.uploaderName.orEmpty(),
                url = url,
                thumbnailUrl = thumb,
                durationMs = (item.duration * 1000L).coerceAtLeast(0L),
                count = item.viewCount,
                uploadedText = item.textualUploadDate,
                isLive = item.streamType.isLive(),
            )
            is ChannelInfoItem -> BrowseItem(
                kind = ContentKind.CHANNEL,
                title = item.name.orEmpty(),
                author = "",
                url = url,
                thumbnailUrl = thumb,
                count = item.subscriberCount,
            )
            is PlaylistInfoItem -> BrowseItem(
                kind = ContentKind.PLAYLIST,
                title = item.name.orEmpty(),
                author = item.uploaderName.orEmpty(),
                url = url,
                thumbnailUrl = thumb,
                count = item.streamCount,
            )
            else -> null
        }
    }
}
