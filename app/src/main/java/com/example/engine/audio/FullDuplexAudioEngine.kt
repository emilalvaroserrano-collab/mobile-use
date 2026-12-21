package com.example.engine.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.core.diagnostics.DiagnosticsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

private const val TAG = "FullDuplexAudio"

class FullDuplexAudioEngine(private val context: Context) {
    private val inputSampleRate = 16000
    private val outputSampleRate = 24000

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var captureJob: Job? = null

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(true)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private var recordedBuffer = ByteArrayOutputStream()
    private var recordingSingleShot = false

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) _amplitude.value = 0f
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        _isSpeakerOn.value = enabled
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = enabled
    }

    @SuppressLint("MissingPermission")
    fun startCapture(
        scope: CoroutineScope,
        echoCancellation: Boolean = true,
        noiseSuppression: Boolean = true,
        onPcmChunk: (ByteArray) -> Unit = {},
    ): Boolean {
        stopCapture()
        return try {
            val minBuf = AudioRecord.getMinBufferSize(
                inputSampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                inputSampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                recorder.release()
                return false
            }

            val sessionId = recorder.audioSessionId
            if (echoCancellation && AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
            if (noiseSuppression && NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }

            recorder.startRecording()
            audioRecord = recorder
            setSpeakerEnabled(_isSpeakerOn.value)

            captureJob = scope.launch(Dispatchers.IO) {
                val buf = ByteArray(1600) // ~50ms @ 16kHz 16-bit mono
                while (isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        if (!_isMuted.value) {
                            val chunk = buf.copyOf(read)
                            val rms = computeRms(chunk)
                            _amplitude.value = (rms / 6000f).coerceIn(0f, 1f)
                            if (recordingSingleShot) {
                                synchronized(recordedBuffer) {
                                    recordedBuffer.write(chunk)
                                }
                            }
                            DiagnosticsManager.incrementAudioSent()
                            onPcmChunk(chunk)
                        } else {
                            _amplitude.value = 0f
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start audio capture", e)
            stopCapture()
            false
        }
    }

    fun startSingleShotRecording(scope: CoroutineScope): Boolean {
        recordedBuffer = ByteArrayOutputStream()
        recordingSingleShot = true
        return startCapture(scope = scope)
    }

    fun stopSingleShotAndBuildWav(): ByteArray? {
        recordingSingleShot = false
        stopCapture()
        val pcm = synchronized(recordedBuffer) { recordedBuffer.toByteArray() }
        recordedBuffer.reset()
        if (pcm.isEmpty()) return null
        return wrapPcmInWav(pcm, inputSampleRate, 1, 16)
    }

    fun ensurePlaybackTrack(): AudioTrack? {
        audioTrack?.let { if (it.state == AudioTrack.STATE_INITIALIZED) return it }
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                outputSampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(outputSampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()
            audioTrack = track
            track
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioTrack", e)
            null
        }
    }

    fun playPcmChunk(pcmBytes: ByteArray) {
        if (pcmBytes.isEmpty()) return
        val track = ensurePlaybackTrack() ?: return
        _isPlaying.value = true
        _amplitude.value = (computeRms(pcmBytes) / 6000f).coerceIn(0.15f, 1f)
        track.write(pcmBytes, 0, pcmBytes.size)
        DiagnosticsManager.incrementAudioReceived()
    }

    fun interruptPlayback() {
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        } catch (_: Exception) {
        }
        _isPlaying.value = false
    }

    fun stopCapture() {
        captureJob?.cancel()
        captureJob = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        audioRecord?.release()
        audioRecord = null
        aec?.release(); aec = null
        ns?.release(); ns = null
        agc?.release(); agc = null
        _amplitude.value = 0f
    }

    fun releaseAll() {
        stopCapture()
        try {
            audioTrack?.stop()
        } catch (_: Exception) {
        }
        audioTrack?.release()
        audioTrack = null
        _isPlaying.value = false
    }

    private fun computeRms(pcm16: ByteArray): Float {
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < pcm16.size) {
            val sample = ((pcm16[i + 1].toInt() shl 8) or (pcm16[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
            count++
            i += 2
        }
        return if (count > 0) sqrt(sum / count).toFloat() else 0f
    }

    private fun wrapPcmInWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalSize = 44 + pcm.size
        val out = ByteArray(totalSize)
        fun writeAscii(offset: Int, text: String) {
            text.forEachIndexed { idx, ch -> out[offset + idx] = ch.code.toByte() }
        }
        fun writeIntLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
            out[offset + 2] = ((v shr 16) and 0xFF).toByte()
            out[offset + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun writeShortLE(offset: Int, v: Int) {
            out[offset] = (v and 0xFF).toByte()
            out[offset + 1] = ((v shr 8) and 0xFF).toByte()
        }
        writeAscii(0, "RIFF")
        writeIntLE(4, 36 + pcm.size)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeIntLE(16, 16)
        writeShortLE(20, 1)
        writeShortLE(22, channels)
        writeIntLE(24, sampleRate)
        writeIntLE(28, byteRate)
        writeShortLE(32, blockAlign)
        writeShortLE(34, bitsPerSample)
        writeAscii(36, "data")
        writeIntLE(40, pcm.size)
        System.arraycopy(pcm, 0, out, 44, pcm.size)
        return out
    }
}
