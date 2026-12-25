package com.wateruse.weartube.data

import android.content.Context
import android.net.Uri
import io.github.yuroyami.kiteaudio.codec.AudioCodec
import io.github.yuroyami.kiteaudio.codec.AudioKodec
import io.github.yuroyami.kiteaudio.codec.DecodeOptions
import io.github.yuroyami.kiteaudio.codec.EncodeTarget
import io.github.yuroyami.kiteaudio.codec.Pcm
import io.github.yuroyami.kiteaudio.core.AudioFormat
import io.github.yuroyami.kiteaudio.core.ChannelLayout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Audio selected by the user through Android's Storage Access Framework.
 * Non-MP3 audio is locally encoded as MP3 and saved in app-private storage.
 */
object OfflineLibrary {
    data class Track(val uri: String, val title: String)

    private const val PREFS = "schnecke_music_offline"
    private const val KEY_TRACKS = "tracks"
    private const val MAX_SOURCE_BYTES = 64L * 1024L * 1024L
    private const val MAX_DECODED_BYTES = 96L * 1024L * 1024L
    private const val MP3_BITRATE = 192_000

    private val lock = Any()
    private lateinit var prefs: android.content.SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun tracks(): List<Track> = synchronized(lock) {
        val raw = prefs.getString(KEY_TRACKS, "[]") ?: "[]"
        runCatching {
            val json = JSONArray(raw)
            buildList {
                for (i in 0 until json.length()) {
                    val item = json.optJSONObject(i) ?: continue
                    val uri = item.optString("uri")
                    if (uri.isNotBlank()) {
                        add(Track(uri, item.optString("title").ifBlank { "Local audio" }))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Must be called on an IO dispatcher; conversion can take several seconds. */
    fun importTrack(context: Context, source: Uri, title: String): Track = synchronized(lock) {
        val sourceBytes = readSourceLimited(context, source)
        val mp3Bytes = convertToMp3(sourceBytes)

        val directory = File(context.filesDir, "offline-music").apply {
            if (!exists() && !mkdirs()) throw IOException("Could not create offline music storage.")
        }
        val id = UUID.randomUUID().toString()
        val temporary = File(directory, "track_" + id + ".mp3.tmp")
        val target = File(directory, "track_" + id + ".mp3")

        try {
            temporary.outputStream().buffered().use { it.write(mp3Bytes) }
            if (!temporary.renameTo(target)) {
                throw IOException("Could not save the converted MP3 in offline storage.")
            }
        } catch (error: Exception) {
            temporary.delete()
            target.delete()
            throw error
        }

        val track = Track(Uri.fromFile(target).toString(), title.ifBlank { "Local audio" })
        val current = tracks().filterNot { it.uri == track.uri }.toMutableList()
        current.add(0, track)
        save(current.take(200))
        track
    }

    private fun readSourceLimited(context: Context, source: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(source)
            ?: throw IOException("The selected audio file could not be opened.")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_SOURCE_BYTES) {
                    throw IOException("This file is larger than the 64 MB import limit.")
                }
                output.write(buffer, 0, count)
            }
            if (total == 0L) throw IOException("The selected file is empty.")
            return output.toByteArray()
        }
    }

    private fun convertToMp3(source: ByteArray): ByteArray {
        val info = AudioKodec.probe(source)
        // Do not re-encode MP3: another lossy encode would only reduce quality.
        if (info.codec == AudioCodec.MP3) return source

        val frameCount = info.durationFrames
        if (frameCount != null) {
            val estimatedPcmBytes = frameCount * info.format.channels.toLong() * 4L
            if (estimatedPcmBytes > MAX_DECODED_BYTES) {
                throw IOException("This track is too long for safe conversion on a watch.")
            }
        }

        val decoded = AudioKodec.decode(
            source,
            DecodeOptions(maxAllocationBytes = MAX_DECODED_BYTES),
        )
        val inputChannels = decoded.format.channels
        val frameCountDecoded = decoded.samples.size / inputChannels
        val decodedBytes = decoded.samples.size.toLong() * 4L
        if (decodedBytes > MAX_DECODED_BYTES) {
            throw IOException("This track is too long for safe conversion on a watch.")
        }

        var samples = decoded.samples
        var outputChannels = inputChannels
        if (outputChannels > 2) {
            samples = Pcm.mixChannels(
                samples = samples,
                frameCount = frameCountDecoded,
                from = decoded.format.channelLayout,
                to = ChannelLayout.STEREO,
            )
            outputChannels = 2
        }
        if (outputChannels !in 1..2) {
            throw IOException("The selected file has an unsupported channel layout.")
        }

        val outputRate = if (decoded.format.sampleRate in setOf(32_000, 44_100, 48_000)) {
            decoded.format.sampleRate
        } else {
            44_100
        }
        if (outputRate != decoded.format.sampleRate) {
            samples = Pcm.resample(
                samples = samples,
                channels = outputChannels,
                inputRate = decoded.format.sampleRate,
                outputRate = outputRate,
            )
        }

        val tags = runCatching { AudioKodec.readTags(source) }.getOrNull()
        return AudioKodec.encode(
            samples = samples,
            format = AudioFormat(outputRate, outputChannels),
            target = EncodeTarget.mp3(bitrate = MP3_BITRATE),
            tags = tags,
        )
    }

    fun remove(context: Context, uri: String) = synchronized(lock) {
        val file = runCatching { File(Uri.parse(uri).path.orEmpty()) }.getOrNull()
        val offlineDir = File(context.filesDir, "offline-music").canonicalFile
        if (file != null) {
            val canonical = runCatching { file.canonicalFile }.getOrNull()
            if (canonical != null && canonical.parentFile == offlineDir) {
                canonical.delete()
            }
        }
        save(tracks().filterNot { it.uri == uri })
    }

    private fun save(items: List<Track>) {
        val json = JSONArray()
        items.forEach { track ->
            json.put(JSONObject().put("uri", track.uri).put("title", track.title))
        }
        prefs.edit().putString(KEY_TRACKS, json.toString()).apply()
    }
}
