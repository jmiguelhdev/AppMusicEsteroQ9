package com.jmhsg.appmusicestero.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.LruCache
import com.jmhsg.appmusicestero.model.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineTrackInfo(
    val artwork: Bitmap?,
    val album: String = "",
    val genre: String = "",
    val year: Long = 0L,
    val durationMs: Long = 0L
)

data class OnlineLyricsResult(
    val lines: List<LyricLine>,
    val isSynced: Boolean
)

/**
 * Fetches HD album artwork (iTunes Search API) and synchronized karaoke lyrics (LRCLIB API)
 * without API keys when Bluetooth (e.g. NWD K2401P) does not transmit cover art or lyrics.
 */
class OnlineArtworkFetcher(private val context: Context) {

    private val trackCache = LruCache<String, OnlineTrackInfo>(24)
    private val lyricsCache = LruCache<String, OnlineLyricsResult>(24)

    fun hasInternet(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun fetch(title: String, artist: String): OnlineTrackInfo? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank()) return@withContext null

        val key = "$cleanTitle|$cleanArtist".lowercase()
        trackCache.get(key)?.let { return@withContext it }

        if (!hasInternet()) return@withContext null

        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        val encoded = try {
            URLEncoder.encode(query, "UTF-8")
        } catch (_: Throwable) {
            return@withContext null
        }

        val apiUrl = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=5"
        val jsonText = httpGetText(apiUrl) ?: return@withContext null

        val parsed = try {
            val root = JSONObject(jsonText)
            val results = root.optJSONArray("results")
            if (results == null || results.length() == 0) return@withContext null

            val artistLower = cleanArtist.lowercase()
            var chosen = results.getJSONObject(0)
            if (artistLower.isNotBlank()) {
                for (i in 0 until results.length()) {
                    val candidate = results.getJSONObject(i)
                    val candArtist = candidate.optString("artistName", "").lowercase()
                    if (candArtist.contains(artistLower) || artistLower.contains(candArtist)) {
                        chosen = candidate
                        break
                    }
                }
            }

            val art100 = chosen.optString("artworkUrl100", "")
            val art600 = if (art100.isNotBlank()) {
                art100.replace("100x100bb", "600x600bb")
            } else ""
            val releaseDate = chosen.optString("releaseDate", "")
            val year = releaseDate.take(4).toLongOrNull() ?: 0L
            val bitmap = if (art600.isNotBlank()) httpGetBitmap(art600) else null
            OnlineTrackInfo(
                artwork = bitmap,
                album = chosen.optString("collectionName", ""),
                genre = chosen.optString("primaryGenreName", ""),
                year = year,
                durationMs = chosen.optLong("trackTimeMillis", 0L)
            )
        } catch (_: Throwable) {
            return@withContext null
        }

        if (parsed.artwork != null || parsed.album.isNotBlank()) {
            trackCache.put(key, parsed)
        }
        parsed
    }

    suspend fun fetchLyrics(title: String, artist: String): OnlineLyricsResult? =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.trim()
            val cleanArtist = artist.trim()
            if (cleanTitle.isBlank()) return@withContext null

            val key = "$cleanTitle|$cleanArtist".lowercase()
            lyricsCache.get(key)?.let { return@withContext it }

            if (!hasInternet()) return@withContext null

            val encTitle = runCatching { URLEncoder.encode(cleanTitle, "UTF-8") }.getOrNull() ?: return@withContext null
            val encArtist = runCatching { URLEncoder.encode(cleanArtist, "UTF-8") }.getOrNull().orEmpty()
            val url = if (encArtist.isNotBlank()) {
                "https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist"
            } else {
                "https://lrclib.net/api/get?track_name=$encTitle"
            }

            val jsonText = httpGetText(url, userAgent = "Q9BTMusic/1.0") ?: return@withContext null
            val result = try {
                val obj = JSONObject(jsonText)
                val synced = obj.optString("syncedLyrics", "").trim()
                val plain = obj.optString("plainLyrics", "").trim()
                when {
                    synced.isNotBlank() && synced != "null" -> {
                        val lines = parseLrc(synced)
                        if (lines.isNotEmpty()) OnlineLyricsResult(lines, isSynced = true) else null
                    }
                    plain.isNotBlank() && plain != "null" -> {
                        val lines = plain.lines()
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .map { LyricLine(timeMs = 0L, text = it) }
                        if (lines.isNotEmpty()) OnlineLyricsResult(lines, isSynced = false) else null
                    }
                    else -> null
                }
            } catch (_: Throwable) {
                null
            }

            if (result != null) {
                lyricsCache.put(key, result)
            }
            result
        }

    private fun parseLrc(lrc: String): List<LyricLine> {
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]\s*(.*)""")
        val out = mutableListOf<LyricLine>()
        for (rawLine in lrc.lines()) {
            val match = regex.matchEntire(rawLine.trim()) ?: continue
            val min = match.groupValues[1].toLongOrNull() ?: 0L
            val sec = match.groupValues[2].toLongOrNull() ?: 0L
            val fracStr = match.groupValues[3]
            val msPart = when (fracStr.length) {
                1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                3 -> fracStr.toLongOrNull() ?: 0L
                else -> 0L
            }
            val text = match.groupValues[4].trim()
            if (text.isNotBlank()) {
                out.add(LyricLine(timeMs = min * 60_000L + sec * 1000L + msPart, text = text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun httpGetText(urlString: String, userAgent: String? = null): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
                if (userAgent != null) setRequestProperty("User-Agent", userAgent)
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpGetBitmap(urlString: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
