package com.joymusic.android.clip

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import androidx.core.net.toUri
import com.joymusic.android.playback.AudioCacheManager
import com.joymusic.android.playback.playbackAudioQuality
import com.joymusic.shared.model.SongItem
import com.joymusic.shared.network.sharedOkHttpClient
import com.joymusic.shared.state.GlobalYouTubeRepository
import com.joymusic.shared.youtube.extraction.models.toContentHints
import com.joymusic.shared.youtube.playback.PlaybackResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

object AudioTrimmer {
    private const val TAG = "AudioTrimmer"

    private val httpClient by lazy {
        sharedOkHttpClient
            .newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun copyLocalUriToFile(
        context: Context,
        uriString: String,
        destinationFile: File,
    ): Boolean {
        return try {
            val uri = uriString.toUri()
            when (uri.scheme) {
                null, "file" -> {
                    val src = File(uri.path ?: uriString)
                    if (!src.isFile || src.length() < 50_000L) return false
                    src.copyTo(destinationFile, overwrite = true)
                    destinationFile.length() > 50_000L
                }
                "content" -> {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        destinationFile.outputStream().use { output ->
                            input.copyTo(output, 64 * 1024)
                        }
                    } ?: return false
                    destinationFile.length() > 50_000L
                }
                else -> false
            }
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Failed copying local audio uri: %s", uriString)
            destinationFile.delete()
            false
        }
    }

    private fun downloadFastWithRanges(
        streamUrl: String,
        headers: Map<String, String>,
        contentLength: Long?,
        destinationFile: File,
    ) {
        val totalBytes = contentLength ?: run {
            val probeReq = Request.Builder()
                .url(streamUrl)
                .header("Range", "bytes=0-0")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            httpClient.newCall(probeReq).execute().use { res ->
                val rangeHeader = res.header("Content-Range")
                rangeHeader?.substringAfterLast('/')?.trim()?.toLongOrNull()
            }
        }

        if (totalBytes != null && totalBytes > 100_000L) {
            val chunkSize = 1024 * 1024L
            destinationFile.outputStream().use { output ->
                var start = 0L
                while (start < totalBytes) {
                    val end = minOf(start + chunkSize - 1L, totalBytes - 1L)
                    val chunkReq = Request.Builder()
                        .url(streamUrl)
                        .header("Range", "bytes=$start-$end")
                        .apply { headers.forEach { (k, v) -> header(k, v) } }
                        .build()

                    httpClient.newCall(chunkReq).execute().use { response ->
                        if (!response.isSuccessful && response.code != 206) {
                            throw IOException("HTTP ${response.code} downloading chunk $start-$end")
                        }
                        val body = response.body ?: throw IOException("Empty chunk body")
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    start = end + 1L
                }
                output.flush()
            }
        } else {
            val req = Request.Builder()
                .url(streamUrl)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                res.body?.byteStream()?.use { input ->
                    destinationFile.outputStream().use { output ->
                        input.copyTo(output, 64 * 1024)
                    }
                }
            }
        }
    }

    suspend fun getOrDownloadSourceAudio(
        context: Context,
        song: SongItem,
        audioCacheManager: AudioCacheManager,
        currentPlaybackResource: PlaybackResource? = null,
    ): File = withContext(Dispatchers.IO) {
        val songId = song.id
        val tempSourceDir = File(context.cacheDir, "source_audio").apply { mkdirs() }
        val cachedSource = File(tempSourceDir, "source_$songId.m4a")
        if (cachedSource.exists() && cachedSource.length() > 50_000L) {
            return@withContext cachedSource
        }

        // 1. Try local cached / downloaded audio from AudioCacheManager
        val cachedResource = audioCacheManager.getCachedPlaybackResource(song, touch = false)
        if (cachedResource != null && copyLocalUriToFile(context, cachedResource.url, cachedSource)) {
            return@withContext cachedSource
        }

        // 2. Try current playback resource if direct file URL
        val directResource =
            currentPlaybackResource
                ?.takeIf { (it.videoId == songId || it.musicVideoId == songId) && it.isDirectFile && !it.isSabr }
                ?: run {
                    val resolver = GlobalYouTubeRepository.streamResolver
                        ?: throw IllegalStateException("Stream resolver unavailable")
                    resolver.resolveRemote(
                        songId,
                        song.toContentHints(),
                        playbackAudioQuality(),
                        sourceSong = song,
                        refresh = false,
                    )
                }

        if (copyLocalUriToFile(context, directResource.url, cachedSource)) {
            return@withContext cachedSource
        }

        val tempDownload = File(tempSourceDir, "source_${songId}_dl_${System.currentTimeMillis()}.m4a")
        if (tempDownload.exists()) tempDownload.delete()

        try {
            downloadFastWithRanges(
                streamUrl = directResource.url,
                headers = directResource.headers,
                contentLength = directResource.contentLengthBytes,
                destinationFile = tempDownload,
            )

            if (tempDownload.length() > 50_000L) {
                if (cachedSource.exists()) cachedSource.delete()
                tempDownload.renameTo(cachedSource)
            } else {
                throw IOException("Downloaded stream file is incomplete or too small")
            }
        } finally {
            if (tempDownload.exists()) {
                tempDownload.delete()
            }
        }

        cachedSource
    }

    suspend fun trimAudio(
        context: Context,
        song: SongItem,
        title: String,
        artist: String,
        startMs: Long,
        endMs: Long,
        audioCacheManager: AudioCacheManager,
        currentPlaybackResource: PlaybackResource? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(endMs > startMs) { "End time must be greater than start time" }

            val sourceFile = getOrDownloadSourceAudio(
                context = context,
                song = song,
                audioCacheManager = audioCacheManager,
                currentPlaybackResource = currentPlaybackResource,
            )

            val clipsDir = File(context.cacheDir, "audio_clips").apply { mkdirs() }
            clipsDir.listFiles()?.filter {
                System.currentTimeMillis() - it.lastModified() > 3600_000L
            }?.forEach { it.delete() }

            val sanitizedTitle = title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(40).trim().ifEmpty { "clip" }
            val sanitizedArtist = artist.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(30).trim()

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(sourceFile.absolutePath)

                var audioTrackIndex = -1
                var audioFormat: MediaFormat? = null

                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        audioFormat = format
                        break
                    }
                }

                if (audioTrackIndex < 0 || audioFormat == null) {
                    throw IllegalStateException("No audio track found in media file")
                }

                val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: ""
                val isOpusOrWebm = mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true)

                val (muxerOutputFormat, extension) = when {
                    isOpusOrWebm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                        Pair(MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, "ogg")
                    }
                    else -> {
                        Pair(MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, "m4a")
                    }
                }

                val clipFileName = if (sanitizedArtist.isNotEmpty()) {
                    "$sanitizedTitle - $sanitizedArtist (Clip).$extension"
                } else {
                    "$sanitizedTitle (Clip).$extension"
                }

                val outputFile = File(clipsDir, clipFileName)
                if (outputFile.exists()) outputFile.delete()

                if (isOpusOrWebm && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    val success = trimAndTranscodeToAac(sourceFile, outputFile, startMs, endMs)
                    if (success && outputFile.exists() && outputFile.length() > 1000L) {
                        return@runCatching outputFile
                    }
                }

                try {
                    val muxer = MediaMuxer(outputFile.absolutePath, muxerOutputFormat)
                    val muxerTrackIndex = muxer.addTrack(audioFormat)
                    muxer.start()

                    extractor.selectTrack(audioTrackIndex)
                    val startUs = startMs * 1000L
                    val endUs = endMs * 1000L
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                    val maxBufferSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                    } else {
                        512 * 1024
                    }.coerceAtLeast(256 * 1024)

                    val buffer = ByteBuffer.allocateDirect(maxBufferSize)
                    val bufferInfo = MediaCodec.BufferInfo()
                    var firstSampleTimeUs = -1L

                    try {
                        while (true) {
                            bufferInfo.offset = 0
                            bufferInfo.size = extractor.readSampleData(buffer, 0)
                            if (bufferInfo.size < 0) break

                            val sampleTimeUs = extractor.sampleTime
                            if (sampleTimeUs > endUs) break

                            if (sampleTimeUs >= startUs) {
                                if (firstSampleTimeUs < 0) {
                                    firstSampleTimeUs = sampleTimeUs
                                }
                                bufferInfo.presentationTimeUs = (sampleTimeUs - firstSampleTimeUs).coerceAtLeast(0L)
                                bufferInfo.flags = extractor.sampleFlags
                                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                            }
                            extractor.advance()
                        }
                    } finally {
                        try {
                            muxer.stop()
                        } catch (e: Exception) {
                            Timber.tag(TAG).e(e, "Error stopping muxer")
                        }
                        muxer.release()
                    }

                    outputFile
                } catch (e: Exception) {
                    Timber.tag(TAG).w(e, "Standard muxing failed, falling back to universal AAC transcode")
                    if (outputFile.exists()) outputFile.delete()
                    val aacFallbackFile = File(clipsDir, "$sanitizedTitle (Clip).m4a")
                    val success = trimAndTranscodeToAac(sourceFile, aacFallbackFile, startMs, endMs)
                    if (success && aacFallbackFile.exists() && aacFallbackFile.length() > 1000L) {
                        aacFallbackFile
                    } else {
                        throw e
                    }
                }
            } finally {
                extractor.release()
            }
        }
    }

    fun trimAndTranscodeToAac(
        sourceFile: File,
        outputAacFile: File,
        startMs: Long = 0L,
        endMs: Long = Long.MAX_VALUE,
    ): Boolean {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var isMuxerStarted = false

        return try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = format
                    extractor.selectTrack(i)
                    break
                }
            }

            if (audioTrack < 0 || inputFormat == null) return false

            val startUs = startMs * 1000L
            val endUs = if (endMs == Long.MAX_VALUE) Long.MAX_VALUE else endMs * 1000L
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME) ?: ""
            val sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }
            val channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }

            decoder = MediaCodec.createDecoderByType(inputMime).apply {
                configure(inputFormat, null, null, 0)
                start()
            }

            val aacFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            if (outputAacFile.exists()) outputAacFile.delete()
            muxer = MediaMuxer(outputAacFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var aacTrackIndex = -1

            val decodeInfo = MediaCodec.BufferInfo()
            val encodeInfo = MediaCodec.BufferInfo()

            var isExtractorEOS = false
            var isDecoderEOS = false
            var isEncoderEOS = false
            var firstPcmPresentationTimeUs = -1L

            while (!isEncoderEOS) {
                if (!isExtractorEOS) {
                    val inIdx = decoder.dequeueInputBuffer(5000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            val sampleTime = extractor.sampleTime
                            if (size < 0 || (endUs != Long.MAX_VALUE && sampleTime > endUs)) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                isExtractorEOS = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, size, sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                if (!isDecoderEOS) {
                    val outIdx = decoder.dequeueOutputBuffer(decodeInfo, 5000L)
                    if (outIdx >= 0) {
                        val pcmBuf = decoder.getOutputBuffer(outIdx)
                        if ((decodeInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            isDecoderEOS = true
                        }

                        if (decodeInfo.size > 0 && pcmBuf != null) {
                            val pcmTime = decodeInfo.presentationTimeUs
                            if (pcmTime >= startUs && pcmTime <= endUs) {
                                if (firstPcmPresentationTimeUs < 0) {
                                    firstPcmPresentationTimeUs = pcmTime
                                }
                                val adjustedPts = (pcmTime - firstPcmPresentationTimeUs).coerceAtLeast(0L)

                                var pcmOffset = decodeInfo.offset
                                var pcmRemaining = decodeInfo.size

                                while (pcmRemaining > 0) {
                                    val encInIdx = encoder.dequeueInputBuffer(5000L)
                                    if (encInIdx >= 0) {
                                        val encInBuf = encoder.getInputBuffer(encInIdx)
                                        if (encInBuf != null) {
                                            encInBuf.clear()
                                            val chunkSize = minOf(pcmRemaining, encInBuf.capacity())
                                            pcmBuf.position(pcmOffset)
                                            pcmBuf.limit(pcmOffset + chunkSize)
                                            encInBuf.put(pcmBuf)

                                            pcmOffset += chunkSize
                                            pcmRemaining -= chunkSize

                                            val flags = if (isDecoderEOS && pcmRemaining == 0) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                                            encoder.queueInputBuffer(encInIdx, 0, chunkSize, adjustedPts, flags)
                                        }
                                    } else {
                                        break
                                    }
                                }
                            }
                        } else if (isDecoderEOS) {
                            val encInIdx = encoder.dequeueInputBuffer(5000L)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                    }
                }

                while (true) {
                    val encOutIdx = encoder.dequeueOutputBuffer(encodeInfo, 5000L)
                    if (encOutIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        break
                    } else if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!isMuxerStarted) {
                            aacTrackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            isMuxerStarted = true
                        }
                    } else if (encOutIdx >= 0) {
                        val aacBuf = encoder.getOutputBuffer(encOutIdx)
                        if (aacBuf != null && encodeInfo.size > 0 && isMuxerStarted) {
                            aacBuf.position(encodeInfo.offset)
                            aacBuf.limit(encodeInfo.offset + encodeInfo.size)
                            muxer.writeSampleData(aacTrackIndex, aacBuf, encodeInfo)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((encodeInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            isEncoderEOS = true
                            break
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error transcoding audio to AAC")
            false
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            decoder?.release()
            try { encoder?.stop() } catch (_: Exception) {}
            encoder?.release()
            if (isMuxerStarted) {
                try { muxer?.stop() } catch (_: Exception) {}
            }
            muxer?.release()
            extractor.release()
        }
    }
}
