package com.voicem4aconverter

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.naman14.androidlame.LameBuilder
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var fileInfo: TextView
    private lateinit var chooseButton: Button
    private lateinit var extractButton: Button
    private lateinit var formatGroup: RadioGroup
    private var selectedUri: Uri? = null
    private var selectedName = "video"
    private val handler = Handler(Looper.getMainLooper())
    private val pickVideo = 100
    private val saveOutput = 101
    private val navy = Color.rgb(13, 20, 38)
    private val panel = Color.rgb(25, 36, 59)
    private val accent = Color.rgb(92, 166, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.decorView.systemUiVisibility = 0
        buildUi()
    }

    private fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun label(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(navy)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(28))
        }
        val brand = label("AUDIO EXTRACTOR", 12f, accent, true)
        brand.letterSpacing = 0.16f
        content.addView(brand)
        content.addView(label("Video to Audio", 30f, Color.WHITE, true), margin(0, 5, 0, 4))
        content.addView(label("Clean, high-quality audio extraction.\nEverything stays on your device.", 15f, Color.rgb(184, 197, 218)), margin(0, 0, 0, 22))

        val fileCard = card()
        fileCard.addView(label("01  •  CHOOSE YOUR VIDEO", 12f, accent, true), margin(0, 0, 0, 12))
        chooseButton = Button(this).apply {
            text = "＋  Select video"
            textSize = 16f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(48, 105, 180), dp(14).toFloat())
            setOnClickListener { chooseVideo() }
        }
        fileCard.addView(chooseButton, LinearLayout.LayoutParams(-1, dp(54)))
        fileInfo = label("No video selected yet", 13f, Color.rgb(184, 197, 218))
        fileCard.addView(fileInfo, margin(0, 12, 0, 0))
        content.addView(fileCard, margin(0, 0, 0, 16))

        val formatCard = card()
        formatCard.addView(label("02  •  OUTPUT FORMAT", 12f, accent, true), margin(0, 0, 12, 4))
        formatGroup = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val wav = RadioButton(this).apply {
            id = View.generateViewId()
            text = "WAV  •  Uncompressed PCM"
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = true
        }
        val mp3 = RadioButton(this).apply {
            id = View.generateViewId()
            text = "MP3  •  High quality 320 kbps"
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        formatGroup.addView(wav)
        formatGroup.addView(mp3)
        formatCard.addView(formatGroup)
        content.addView(formatCard, margin(0, 0, 0, 16))

        val qualityCard = card()
        qualityCard.addView(label("QUALITY NOTES", 12f, accent, true), margin(0, 0, 0, 8))
        qualityCard.addView(label("WAV keeps the decoded audio uncompressed. MP3 is encoded at 320 kbps for high-quality, smaller files. Neither format can restore detail missing from the original video.", 13f, Color.rgb(190, 202, 222)))
        content.addView(qualityCard, margin(0, 0, 0, 18))

        extractButton = Button(this).apply {
            text = "Extract audio"
            textSize = 17f
            isAllCaps = false
            isEnabled = false
            setTextColor(Color.WHITE)
            background = rounded(accent, dp(16).toFloat())
            setOnClickListener { createOutput() }
        }
        content.addView(extractButton, LinearLayout.LayoutParams(-1, dp(56)))
        status = label("Ready when you are. Select a video to begin.", 13f, Color.rgb(184, 197, 218))
        status.gravity = Gravity.CENTER
        content.addView(status, margin(0, 14, 0, 0))
        content.addView(label("Private • Offline processing • No account required", 11f, Color.rgb(130, 149, 179)).apply { gravity = Gravity.CENTER }, margin(0, 26, 0, 0))

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(panel, dp(18).toFloat())
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun margin(l: Int, t: Int, r: Int, b: Int) = LinearLayout.LayoutParams(-1, -2).apply {
        setMargins(dp(l), dp(t), dp(r), dp(b))
    }

    private fun chooseVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(intent, pickVideo)
    }

    private fun createOutput() {
        val mp3 = formatGroup.checkedRadioButtonId == formatGroup.getChildAt(1).id
        val ext = if (mp3) "mp3" else "wav"
        val mime = if (mp3) "audio/mpeg" else "audio/wav"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, "${safeName(selectedName)}_audio.$ext")
        }
        startActivityForResult(intent, saveOutput)
    }

    private fun safeName(name: String): String =
        name.substringBeforeLast('.', name).replace(Regex("[^A-Za-z0-9_-]"), "_").take(48).ifBlank { "video" }

    @Deprecated("Deprecated by Android; retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        if (requestCode == pickVideo) {
            selectedUri = data.data
            selectedName = queryDisplayName(data.data!!) ?: "video"
            fileInfo.text = "Selected: $selectedName"
            extractButton.isEnabled = true
            status.text = "Choose WAV or MP3, then tap Extract audio."
        } else if (requestCode == saveOutput) {
            val input = selectedUri ?: return
            val output = data.data ?: return
            val mp3 = formatGroup.checkedRadioButtonId == formatGroup.getChildAt(1).id
            setBusy(true, "Preparing audio… Keep the app open.")
            thread {
                val raw = File(cacheDir, "decoded_audio.pcm")
                val wav = File(cacheDir, "decoded_audio.wav")
                val encoded = File(cacheDir, "encoded_audio.mp3")
                try {
                    val info = decodeVideoAudio(input, raw)
                    writeWavHeader(raw, wav, info.first, info.second)
                    val finalFile = if (mp3) {
                        encodePcmToMp3(wav, encoded)
                        encoded
                    } else wav
                    contentResolver.openOutputStream(output, "w").use { dest ->
                        requireNotNull(dest) { "Could not create the output file." }
                        FileInputStream(finalFile).use { it.copyTo(dest, 256 * 1024) }
                    }
                    handler.post {
                        setBusy(false, "Done! Saved ${if (mp3) "320 kbps MP3" else "uncompressed WAV"}.")
                        Toast.makeText(this, "Audio extracted successfully", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    handler.post { setBusy(false, "Could not extract audio: ${e.message ?: "Unsupported video"}") }
                } finally {
                    raw.delete(); wav.delete(); encoded.delete()
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) { null }
    }

    private fun setBusy(busy: Boolean, message: String) {
        chooseButton.isEnabled = !busy
        extractButton.isEnabled = !busy && selectedUri != null
        formatGroup.isEnabled = !busy
        for (i in 0 until formatGroup.childCount) formatGroup.getChildAt(i).isEnabled = !busy
        status.text = message
    }

    // Decode the video's selected audio track to 16-bit PCM using Android's native codecs.
    private fun decodeVideoAudio(uri: Uri, pcmFile: File): Pair<Int, Int> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(this, uri, null)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = f
                    break
                }
            }
            require(audioTrack >= 0 && inputFormat != null) { "No audio track was found in this video." }
            extractor.selectTrack(audioTrack)
            val mime = inputFormat!!.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()
            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            pcmFile.outputStream().buffered(256 * 1024).use { out ->
                val info = MediaCodec.BufferInfo()
                while (!outputDone) {
                    if (!inputDone) {
                        val index = decoder.dequeueInputBuffer(10000)
                        if (index >= 0) {
                            val buffer = decoder.getInputBuffer(index)!!
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    when (val outIndex = decoder.dequeueOutputBuffer(info, 10000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = decoder.outputFormat
                            sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (android.os.Build.VERSION.SDK_INT >= 24 && of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outIndex >= 0) {
                            val buffer = decoder.getOutputBuffer(outIndex)
                            if (buffer != null && info.size > 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val chunk = ByteArray(info.size)
                                buffer.get(chunk)
                                when (pcmEncoding) {
                                    AudioFormat.ENCODING_PCM_FLOAT -> {
                                        val floats = ByteBuffer.wrap(chunk).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
                                        val converted = ByteArray(floats.remaining() * 2)
                                        var p = 0
                                        while (floats.hasRemaining()) {
                                            val s = (floats.get().coerceIn(-1f, 1f) * 32767f).toInt()
                                            converted[p++] = (s and 0xff).toByte()
                                            converted[p++] = ((s shr 8) and 0xff).toByte()
                                        }
                                        out.write(converted)
                                    }
                                    AudioFormat.ENCODING_PCM_8BIT -> {
                                        val converted = ByteArray(chunk.size * 2)
                                        var p = 0
                                        for (b in chunk) {
                                            val sample = ((b.toInt() and 0xff) - 128) shl 8
                                            converted[p++] = (sample and 0xff).toByte()
                                            converted[p++] = ((sample shr 8) and 0xff).toByte()
                                        }
                                        out.write(converted)
                                    }
                                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                        require(chunk.size % 3 == 0) { "Invalid packed 24-bit PCM frame." }
                                        val converted = ByteArray((chunk.size / 3) * 2)
                                        var src = 0
                                        var dst = 0
                                        while (src + 2 < chunk.size) {
                                            val sample = (chunk[src].toInt() and 255) or
                                                ((chunk[src + 1].toInt() and 255) shl 8) or
                                                (chunk[src + 2].toInt() shl 16)
                                            val s16 = (sample shr 8) and 0xffff
                                            converted[dst++] = (s16 and 255).toByte()
                                            converted[dst++] = ((s16 shr 8) and 255).toByte()
                                            src += 3
                                        }
                                        out.write(converted)
                                    }
                                    AudioFormat.ENCODING_PCM_32BIT -> {
                                        require(chunk.size % 4 == 0) { "Invalid 32-bit PCM frame." }
                                        val converted = ByteArray((chunk.size / 4) * 2)
                                        var src = 0
                                        var dst = 0
                                        while (src + 3 < chunk.size) {
                                            val sample = (chunk[src].toInt() and 255) or
                                                ((chunk[src + 1].toInt() and 255) shl 8) or
                                                ((chunk[src + 2].toInt() and 255) shl 16) or
                                                (chunk[src + 3].toInt() shl 24)
                                            val s16 = (sample shr 16) and 0xffff
                                            converted[dst++] = (s16 and 255).toByte()
                                            converted[dst++] = ((s16 shr 8) and 255).toByte()
                                            src += 4
                                        }
                                        out.write(converted)
                                    }
                                    AudioFormat.ENCODING_PCM_16BIT -> out.write(chunk)
                                    else -> throw IllegalArgumentException("This device returned an unsupported PCM audio format ($pcmEncoding).")
                                }
                            }
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                            decoder.releaseOutputBuffer(outIndex, false)
                        }
                    }
                }
            }
            require(pcmFile.exists() && pcmFile.length() > 0L) { "The video did not contain decodable audio." }
            require(sampleRate in 8000..192000) { "Unsupported audio sample rate: $sampleRate Hz." }
            require(channels in 1..8) { "Unsupported channel layout." }
            return Pair(sampleRate, channels)
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    private fun writeWavHeader(raw: File, wav: File, sampleRate: Int, channels: Int) {
        val dataSize = raw.length()
        require(dataSize <= 0x7ffff000L) { "WAV output is too large for standard WAV format." }
        wav.outputStream().buffered(256 * 1024).use { out ->
            fun writeInt(v: Long) { repeat(4) { out.write(((v shr (it * 8)) and 0xff).toInt()) } }
            fun writeShort(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff) }
            out.write("RIFF".toByteArray(Charsets.US_ASCII)); writeInt(dataSize + 36)
            out.write("WAVE".toByteArray(Charsets.US_ASCII))
            out.write("fmt ".toByteArray(Charsets.US_ASCII)); writeInt(16)
            writeShort(1); writeShort(channels); writeInt(sampleRate.toLong())
            writeInt(sampleRate.toLong() * channels * 2); writeShort(channels * 2); writeShort(16)
            out.write("data".toByteArray(Charsets.US_ASCII)); writeInt(dataSize)
            FileInputStream(raw).use { it.copyTo(out, 256 * 1024) }
        }
    }

    private data class WavInfo(val channels: Int, val sampleRate: Int, val dataBytes: Long) {
        val frameBytes get() = channels * 2
    }

    private fun parsePcmWav(input: InputStream): WavInfo {
        val header = ByteArray(44)
        var p = 0
        while (p < header.size) {
            val n = input.read(header, p, header.size - p)
            if (n < 0) throw IllegalArgumentException("Generated WAV is incomplete.")
            p += n
        }
        fun u16(i: Int) = (header[i].toInt() and 255) or ((header[i + 1].toInt() and 255) shl 8)
        fun u32(i: Int) = (u16(i).toLong() or (u16(i + 2).toLong() shl 16))
        require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" && String(header, 8, 4, Charsets.US_ASCII) == "WAVE")
        val channels = u16(22)
        val rate = u32(24).toInt()
        val bits = u16(34)
        require(bits == 16 && channels in 1..2) { "MP3 export supports mono or stereo audio." }
        return WavInfo(channels, rate, u32(40))
    }

    private fun encodePcmToMp3(wavFile: File, mp3File: File) {
        BufferedInputStream(FileInputStream(wavFile), 128 * 1024).use { input ->
            val wav = parsePcmWav(input)
            val lame = LameBuilder().setInSampleRate(wav.sampleRate).setOutSampleRate(wav.sampleRate)
                .setOutChannels(wav.channels).setOutBitrate(320).setQuality(2).build()
            try {
                mp3File.outputStream().buffered(128 * 1024).use { output ->
                    val raw = ByteArray(1152 * wav.frameBytes)
                    val encoded = ByteArray(16384)
                    var remaining = wav.dataBytes
                    while (remaining > 0) {
                        val wanted = min(raw.size.toLong(), remaining).toInt()
                        var got = 0
                        while (got < wanted) {
                            val n = input.read(raw, got, wanted - got)
                            if (n < 0) break
                            got += n
                        }
                        got -= got % wav.frameBytes
                        if (got <= 0) break
                        val samples = ShortArray(got / 2)
                        var j = 0
                        var k = 0
                        while (j < got) {
                            samples[k++] = (((raw[j].toInt() and 255) or (raw[j + 1].toInt() shl 8))).toShort()
                            j += 2
                        }
                        val count = lame.encodeBufferInterLeaved(samples, got / wav.frameBytes, encoded)
                        if (count > 0) output.write(encoded, 0, count)
                        remaining -= got
                    }
                    val tail = lame.flush(encoded)
                    if (tail > 0) output.write(encoded, 0, tail)
                }
            } finally { lame.close() }
        }
        check(mp3File.exists() && mp3File.length() > 0) { "MP3 encoder returned an empty file." }
    }
}
