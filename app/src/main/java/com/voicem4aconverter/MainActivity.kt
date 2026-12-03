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
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.graphics.Typeface
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import io.auxo.ame.Mp3Encoder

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
        startActivityForResult(intent, saveM4a)
    }

    @Deprecated("Deprecated by Android; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        if (requestCode == pickWav) {
            selectedUri = data.data
            convertButton.isEnabled = true
            status.text = "WAV selected. Tap Convert to M4A."
        } else if (requestCode == saveMp3) {
            val inputUri = selectedUri ?: return
            val outputUri = data.data ?: return
            setBusy(true, "Converting audio… Please keep the app open.")
            thread {
                try {
                    val temp = File(cacheDir, "voice_mp3_output.mp3")
                    contentResolver.openInputStream(inputUri).use { source ->
                        requireNotNull(source) { "Could not open the selected WAV file." }
                        source.copyTo(temp.outputStream())
                    }
                    contentResolver.openOutputStream(outputUri, "w").use { destination ->
                        requireNotNull(destination) { "Could not create the output file." }
                        encodeWavToMp3(temp, File(cacheDir, "encoded_voice.mp3"))
                        val encoded = File(cacheDir, "encoded_voice.mp3")
                        FileInputStream(encoded).use { it.copyTo(destination) }
                        encoded.delete()
                    }
                    temp.delete()
                    mainHandler.post {
                        setBusy(false, "Conversion complete! Your MP3 file has been saved.")
                        Toast.makeText(this, "MP3 saved successfully", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        setBusy(false, "Conversion failed: ${e.message ?: "Unsupported WAV file"}")
                    }
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        chooseButton.isEnabled = !busy
        convertButton.isEnabled = !busy && selectedUri != null
        status.text = message
    }

    private data class WavInfo(
        val channels: Int,
        val sampleRate: Int,
        val bitsPerSample: Int,
        val dataBytes: Long
    ) {
        val bytesPerSample: Int get() = bitsPerSample / 8
        val frameBytes: Int get() = channels * bytesPerSample
    }

    private fun readExact(input: InputStream, count: Int): ByteArray {
        val result = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(result, offset, count - offset)
            if (n < 0) throw IllegalArgumentException("The WAV file is incomplete.")
            offset += n
        }
        return result
    }

    private fun u16(b: ByteArray, i: Int = 0): Int =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)

    private fun u32(b: ByteArray, i: Int = 0): Long =
        (u16(b, i).toLong() or (u16(b, i + 2).toLong() shl 16))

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
                require(size >= 16 && size <= 65536) { "Unsupported WAV format header." }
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

    private fun pcmTo16(raw: ByteArray, samples: Int, bits: Int, out: ByteBuffer): Int {
        var p = 0
        repeat(samples) {
            val value = when (bits) {
                8 -> ((raw[p].toInt() and 0xff) - 128) shl 8
                16 -> {
                    val v = (raw[p].toInt() and 0xff) or (raw[p + 1].toInt() shl 8)
                    p += 1
                    v
                }
                24 -> {
                    var v = (raw[p].toInt() and 0xff) or
                            ((raw[p + 1].toInt() and 0xff) shl 8) or
                            (raw[p + 2].toInt() shl 16)
                    if (v and 0x800000 != 0) v = v or -0x1000000
                    p += 2
                    v shr 8
                }
                else -> {
                    val v = (raw[p].toInt() and 0xff) or
                            ((raw[p + 1].toInt() and 0xff) shl 8) or
                            ((raw[p + 2].toInt() and 0xff) shl 16) or
                            (raw[p + 3].toInt() shl 24)
                    p += 3
                    v shr 16
                }
            }
            p += 1
            out.putShort(value.coerceIn(-32768, 32767).toShort())
        }
        return samples * 2
    }

    private fun encodeWavToMp3(inputWav: File, outputMp3: File) {
        val finished = CountDownLatch(1)
        var failed = false
        try {
            Mp3Encoder.encode(
                inputWav.absolutePath,
                outputMp3.absolutePath,
                object : Mp3Encoder.Callback {
                    override fun onStart() {}
                    override fun onProgress(total: Int, current: Int) {}
                    override fun onComplete() { finished.countDown() }
                    override fun onError() {
                        failed = true
                        finished.countDown()
                    }
                }
            )
            check(finished.await(10, TimeUnit.MINUTES)) { "MP3 conversion timed out." }
            check(!failed && outputMp3.exists() && outputMp3.length() > 0) {
                "MP3 encoder could not convert this WAV file."
            }
        } finally {
            inputWav.delete()
        }
    }
}
