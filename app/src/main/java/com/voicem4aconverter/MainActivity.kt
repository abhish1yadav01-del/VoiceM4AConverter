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
import java.io.File
import java.io.FileInputStream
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
                try {
                    val temp = File(cacheDir, "voice_mp3_output.mp3")
                    contentResolver.openInputStream(inputUri).use { source ->
                        requireNotNull(source) { "Could not open the selected WAV file." }
                        temp.outputStream().use { out -> source.copyTo(out) }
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
