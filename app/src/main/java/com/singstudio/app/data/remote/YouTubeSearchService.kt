package com.singstudio.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String
)

/**
 * Official YouTube Data API v3 search client.
 * - Strictly complies with YouTube API Services Terms.
 * - Only searches video metadata when the user supplies their own API key in Settings.
 * - Never downloads media or extracts audio/video streams.
 */
@Singleton
class YouTubeSearchService @Inject constructor() {

    suspend fun searchVideos(
        query: String,
        apiKey: String,
        maxResults: Int = 10
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add a YouTube Data API v3 key in Settings to enable search, or paste any YouTube video URL directly.")
            )
        }
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        runCatching {
            val encodedQuery = URLEncoder.encode(trimmedQuery, Charsets.UTF_8.name())
            val endpoint = "https://www.googleapis.com/youtube/v3/search" +
                "?part=snippet&type=video&videoEmbeddable=true" +
                "&maxResults=${maxResults.coerceIn(1, 20)}" +
                "&q=$encodedQuery&key=${URLEncoder.encode(apiKey.trim(), Charsets.UTF_8.name())}"

            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
            }

            try {
                val code = connection.responseCode
                val body = if (code in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    val err = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    throw IllegalStateException("YouTube API error ($code): ${err.take(200)}")
                }

                val root = JSONObject(body)
                val items = root.optJSONArray("items") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until items.length()) {
                        val item = items.getJSONObject(i)
                        val idObj = item.optJSONObject("id") ?: continue
                        val videoId = idObj.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                        val snippet = item.optJSONObject("snippet") ?: continue
                        val title = snippet.optString("title", "YouTube Video")
                        val channel = snippet.optString("channelTitle", "")
                        val thumbs = snippet.optJSONObject("thumbnails")
                        val thumbUrl = thumbs?.optJSONObject("high")?.optString("url")
                            ?: thumbs?.optJSONObject("medium")?.optString("url")
                            ?: thumbs?.optJSONObject("default")?.optString("url")
                            ?: "https://img.youtube.com/vi/$videoId/hqdefault.jpg"

                        add(
                            YouTubeSearchResult(
                                videoId = videoId,
                                title = title,
                                channelTitle = channel,
                                thumbnailUrl = thumbUrl
                            )
                        )
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}
