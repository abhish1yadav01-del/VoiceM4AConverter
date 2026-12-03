package com.voicem4aconverter

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.Typeface
import com.naman14.androidlame.LameBuilder
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var chooseButton: Button
    private lateinit var convertButton: Button
    private var selectedUri: Uri? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pickWav = 10
    private val saveMp3 = 11

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 48, 28, 28)
        }
        val heading = TextView(this).apply {
            text = "Voice MP3 Converter"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Convert WAV audio into MP3 directly on your phone."
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 26)
        }
        chooseButton = Button(this).apply {
            text = "1. Select WAV file"
            setOnClickListener { chooseWav() }
        }
        convertButton = Button(this).apply {
            text = "2. Convert to MP3"
            isEnabled = false
            setOnClickListener { createOutput() }
        }
        status = TextView(this).apply {
            text = "Select a WAV audio file to begin."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 0)
        }
        layout.addView(heading)
        layout.addView(subtitle)
        layout.addView(chooseButton, LinearLayout.LayoutParams(-1, -2))
        layout.addView(convertButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        layout.addView(status, LinearLayout.LayoutParams(-1, -2))
        setContentView(layout)
    }

    private fun chooseWav() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, pickWav)
    }

    private fun createOutput() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_TITLE, "converted_audio.mp3")
        }
        startActivityForResult(intent, saveMp3)
    }

    @Deprecated("Deprecated by Android; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        if (requestCode == pickWav) {
            selectedUri = data.data
            convertButton.isEnabled = true
            status.text = "WAV selected. Tap Convert to MP3."
        } else if (requestCode == saveMp3) {
            val inputUri = selectedUri ?: return
            val outputUri = data.data ?: return
            setBusy(true, "Converting audio… Please keep the app open.")
            thread {
                val tempWav = File(cacheDir, "source_audio.wav")
                val tempMp3 = File(cacheDir, "converted_audio.mp3")
                try {
                    contentResolver.openInputStream(inputUri).use { source ->
                        requireNotNull(source) { "Could not open the selected WAV file." }
                        tempWav.outputStream().use { destination -> source.copyTo(destination) }
                    }
                    encodeWavToMp3(tempWav, tempMp3)
                    contentResolver.openOutputStream(outputUri, "w").use { destination ->
                        requireNotNull(destination) { "Could not create the output file." }
                        FileInputStream(tempMp3).use { it.copyTo(destination) }
                    }
                    mainHandler.post {
                        setBusy(false, "Conversion complete! Your MP3 file has been saved.")
                        Toast.makeText(this, "MP3 saved successfully", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        setBusy(false, "Conversion failed: ${e.message ?: "Unsupported WAV file"}")
                    }
                } finally {
                    tempWav.delete()
                    tempMp3.delete()
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        chooseButton.isEnabled = !busy
        convertButton.isEnabled = !busy && selectedUri != null
        status.text = message
    }

    private data class WavInfo(val channels: Int, val sampleRate: Int, val bits: Int, val dataBytes: Long) {
        val bytesPerSample = bits / 8
        val frameBytes = channels * bytesPerSample
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val bytes = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(bytes, offset, count - offset)
            if (n < 0) throw IllegalArgumentException("The WAV file is incomplete.")
            offset += n
        }
        return bytes
    }

    private fun u16(b: ByteArray, i: Int = 0): Int =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)

    private fun u32(b: ByteArray, i: Int = 0): Long =
        u16(b, i).toLong() or (u16(b, i + 2).toLong() shl 16)

    private fun skipExact(input: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val skipped = input.skip(left)
            if (skipped > 0) left -= skipped
            else {
                if (input.read() < 0) throw IllegalArgumentException("Invalid WAV header.")
                left--
            }
        }
    }

    private fun parseWav(input: InputStream): WavInfo {
        val riff = readExact(input, 12)
        require(String(riff, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(riff, 8, 4, Charsets.US_ASCII) == "WAVE") {
            "This file is not a standard WAV file."
        }
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var format = 0
        while (true) {
            val chunk = readExact(input, 8)
            val id = String(chunk, 0, 4, Charsets.US_ASCII)
            val size = u32(chunk, 4)
            if (id == "fmt ") {
                require(size in 16L..65536L) { "Unsupported WAV format header." }
                val fmt = readExact(input, 16)
                format = u16(fmt, 0)
                channels = u16(fmt, 2)
                sampleRate = u32(fmt, 4).toInt()
                bits = u16(fmt, 14)
                skipExact(input, size - 16)
                if (size % 2L != 0L) skipExact(input, 1)
            } else if (id == "data") {
                require(format == 1) { "Only uncompressed PCM WAV files are supported." }
                require(channels in 1..2) { "Only mono and stereo WAV files are supported." }
                require(sampleRate in 8000..48000) { "Sample rate must be between 8 kHz and 48 kHz." }
                require(bits in listOf(8, 16, 24, 32)) { "Supported WAV bit depths are 8, 16, 24 and 32 bit." }
                return WavInfo(channels, sampleRate, bits, size)
            } else {
                skipExact(input, size + (size % 2L))
            }
        }
    }

    private fun convertToShorts(raw: ByteArray, sampleCount: Int, bits: Int): ShortArray {
        val result = ShortArray(sampleCount)
        var p = 0
        for (i in 0 until sampleCount) {
            val sample = when (bits) {
                8 -> ((raw[p].toInt() and 0xff) - 128) shl 8
                16 -> (raw[p].toInt() and 0xff) or (raw[p + 1].toInt() shl 8)
                24 -> {
                    var v = (raw[p].toInt() and 0xff) or
                        ((raw[p + 1].toInt() and 0xff) shl 8) or (raw[p + 2].toInt() shl 16)
                    if (v and 0x800000 != 0) v = v or -0x1000000
                    v shr 8
                }
                else -> {
                    val v = (raw[p].toInt() and 0xff) or
                        ((raw[p + 1].toInt() and 0xff) shl 8) or
                        ((raw[p + 2].toInt() and 0xff) shl 16) or (raw[p + 3].toInt() shl 24)
                    v shr 16
                }
            }
            p += bits / 8
            result[i] = sample.coerceIn(-32768, 32767).toShort()
        }
        return result
    }

    private fun encodeWavToMp3(inputFile: File, outputFile: File) {
        BufferedInputStream(FileInputStream(inputFile), 64 * 1024).use { input ->
            val wav = parseWav(input)
            val lame = LameBuilder()
                .setInSampleRate(wav.sampleRate)
                .setOutSampleRate(wav.sampleRate)
                .setOutChannels(wav.channels)
                .setOutBitrate(192)
                .setQuality(2)
                .build()
            try {
                outputFile.outputStream().buffered().use { output ->
                    val raw = ByteArray(1152 * wav.frameBytes)
                    val mp3 = ByteArray(8192)
                    var remaining = wav.dataBytes
                    while (remaining >= wav.frameBytes) {
                        val wanted = minOf(raw.size.toLong(), remaining).toInt()
                        var got = 0
                        while (got < wanted) {
                            val n = input.read(raw, got, wanted - got)
                            if (n < 0) break
                            got += n
                        }
                        got -= got % wav.frameBytes
                        if (got == 0) break
                        val samplesPerChannel = got / wav.frameBytes
                        val pcm = convertToShorts(raw, samplesPerChannel * wav.channels, wav.bits)
                        val encoded = lame.encodeBufferInterLeaved(pcm, samplesPerChannel, mp3)
                        if (encoded > 0) output.write(mp3, 0, encoded)
                        remaining -= got
                    }
                    val flushed = lame.flush(mp3)
                    if (flushed > 0) output.write(mp3, 0, flushed)
                }
            } finally {
                lame.close()
            }
        }
        check(outputFile.exists() && outputFile.length() > 0) { "MP3 encoder produced an empty file." }
    }
}
