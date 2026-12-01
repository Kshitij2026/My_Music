package com.mymusicapp.data.api

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Wraps an HTTP [DataSource] and splits open-ended `googlevideo.com` GET requests into
 * bounded HTTP `Range` chunks (default 512 KB).
 *
 * YouTube's CDN heavily rate-limits open-ended `Range: bytes=0-` / unbounded requests to
 * ~32 KB/s, whereas bounded `Range: bytes=start-end` requests transfer at full CDN speed
 * (typically 4-10 MB/s), reducing initial buffering from tens of seconds to ~100 ms.
 */
@OptIn(UnstableApi::class)
class YouTubeChunkedDataSource(
    private val upstream: DataSource,
    private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES
) : DataSource {

    companion object {
        const val DEFAULT_CHUNK_SIZE_BYTES = 512L * 1024L

        internal fun shouldChunkRequest(
            host: String?,
            encodedQuery: String?,
            httpMethod: Int,
            length: Long,
            chunkSizeBytes: Long
        ): Boolean {
            if (httpMethod != DataSpec.HTTP_METHOD_GET) return false
            val isGoogleVideo = host?.contains("googlevideo.com", ignoreCase = true) == true
            if (!isGoogleVideo) return false
            if (encodedQuery?.contains("range=", ignoreCase = true) == true) return false
            return length == C.LENGTH_UNSET.toLong() || length > chunkSizeBytes
        }

        internal fun parseTotalLengthFromContentRange(headers: Map<String, List<String>>): Long {
            val value = headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?: return C.LENGTH_UNSET.toLong()
            val slashIdx = value.lastIndexOf('/')
            if (slashIdx < 0 || slashIdx == value.lastIndex) return C.LENGTH_UNSET.toLong()
            return value.substring(slashIdx + 1).trim().toLongOrNull() ?: C.LENGTH_UNSET.toLong()
        }
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return YouTubeChunkedDataSource(upstreamFactory.createDataSource(), chunkSizeBytes)
        }
    }

    private var baseDataSpec: DataSpec? = null
    private var chunkingActive = false
    private var upstreamOpened = false
    private var serverIgnoredRanges = false
    private var currentPosition = 0L
    private var requestedEndPosition = Long.MAX_VALUE
    private var totalResourceLength = C.LENGTH_UNSET.toLong()
    private var chunkBytesRemaining = C.LENGTH_UNSET.toLong()

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        baseDataSpec = dataSpec
        val needsChunking = shouldChunkRequest(
            host = dataSpec.uri.host,
            encodedQuery = dataSpec.uri.encodedQuery,
            httpMethod = dataSpec.httpMethod,
            length = dataSpec.length,
            chunkSizeBytes = chunkSizeBytes
        )

        if (!needsChunking) {
            chunkingActive = false
            val opened = upstream.open(dataSpec)
            upstreamOpened = true
            return opened
        }

        chunkingActive = true
        serverIgnoredRanges = false
        currentPosition = dataSpec.position
        totalResourceLength = C.LENGTH_UNSET.toLong()
        requestedEndPosition = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            Long.MAX_VALUE
        } else {
            dataSpec.position + dataSpec.length
        }

        if (!openNextChunk(isInitialOpen = true)) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        return when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> {
                if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
                    minOf(dataSpec.length, (totalResourceLength - dataSpec.position).coerceAtLeast(0L))
                } else {
                    dataSpec.length
                }
            }
            totalResourceLength != C.LENGTH_UNSET.toLong() -> {
                (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
            }
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!chunkingActive) {
            return upstream.read(buffer, offset, length)
        }

        while (true) {
            if (chunkBytesRemaining == 0L) {
                closeUpstreamQuietly()
                if (isAtEndOfStream()) return C.RESULT_END_OF_INPUT
                if (!openNextChunk(isInitialOpen = false)) return C.RESULT_END_OF_INPUT
            }

            val toRead = if (chunkBytesRemaining != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), chunkBytesRemaining).toInt()
            } else {
                length
            }

            val bytesRead = upstream.read(buffer, offset, toRead)
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                closeUpstreamQuietly()
                if (serverIgnoredRanges || isAtEndOfStream()) {
                    return C.RESULT_END_OF_INPUT
                }
                if (!openNextChunk(isInitialOpen = false)) {
                    return C.RESULT_END_OF_INPUT
                }
                continue
            }

            currentPosition += bytesRead
            if (chunkBytesRemaining != C.LENGTH_UNSET.toLong()) {
                chunkBytesRemaining = (chunkBytesRemaining - bytesRead).coerceAtLeast(0L)
            }
            return bytesRead
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    @Throws(IOException::class)
    override fun close() {
        baseDataSpec = null
        chunkingActive = false
        serverIgnoredRanges = false
        chunkBytesRemaining = C.LENGTH_UNSET.toLong()
        totalResourceLength = C.LENGTH_UNSET.toLong()
        closeUpstreamQuietly()
    }

    private fun isAtEndOfStream(): Boolean {
        if (currentPosition >= requestedEndPosition) return true
        if (totalResourceLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalResourceLength) return true
        return false
    }

    @Throws(IOException::class)
    private fun openNextChunk(isInitialOpen: Boolean): Boolean {
        val spec = baseDataSpec ?: return false
        if (isAtEndOfStream()) return false

        var nextChunkLen = chunkSizeBytes
        if (requestedEndPosition != Long.MAX_VALUE) {
            nextChunkLen = minOf(nextChunkLen, requestedEndPosition - currentPosition)
        }
        if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
            nextChunkLen = minOf(nextChunkLen, totalResourceLength - currentPosition)
        }
        if (nextChunkLen <= 0L) return false

        val chunkSpec = DataSpec.Builder()
            .setUri(spec.uri)
            .setHttpMethod(spec.httpMethod)
            .setHttpRequestHeaders(spec.httpRequestHeaders)
            .setPosition(currentPosition)
            .setLength(nextChunkLen)
            .setKey(spec.key)
            .setFlags(spec.flags)
            .build()

        val chunkOpened = try {
            upstream.open(chunkSpec)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (!isInitialOpen && e.responseCode == 416) {
                return false
            }
            throw e
        }

        upstreamOpened = true
        chunkBytesRemaining = chunkOpened

        val contentRangeTotal = parseTotalLengthFromContentRange(upstream.responseHeaders)
        if (contentRangeTotal != C.LENGTH_UNSET.toLong()) {
            totalResourceLength = contentRangeTotal
        } else if (isInitialOpen && currentPosition == 0L) {
            // Upstream returned a non-206 full response without Content-Range.
            serverIgnoredRanges = true
            if (chunkOpened != C.LENGTH_UNSET.toLong()) {
                totalResourceLength = chunkOpened
            }
        }
        return true
    }

    @Throws(IOException::class)
    private fun closeUpstreamQuietly() {
        if (!upstreamOpened) return
        upstreamOpened = false
        upstream.close()
    }
}
