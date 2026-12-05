package com.nocturne.music.playback

import com.nocturne.music.playback.audio.AudioBlock
import com.nocturne.music.playback.audio.FloatAudioProcessor

/** Float32 DSP wrapper around Square's DUET STFT [CentreExtractor] vocal remover. */
class VocalRemoverProcessor : FloatAudioProcessor {

    @Volatile
    var amount: Float = 0f

    private val extractor = CentreExtractor()
    private var sampleRate: Int = 48_000
    private var channelCount: Int = 2
    private var wasActive: Boolean = false

    val isActive: Boolean get() = amount > MIN_ACTIVE_AMOUNT

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        extractor.reset()
        wasActive = false
    }

    override fun process(block: AudioBlock) {
        val level = amount.coerceIn(0f, 1f)
        if (level <= MIN_ACTIVE_AMOUNT || channelCount != 2 || block.channelCount != 2) {
            if (wasActive) {
                extractor.reset()
                wasActive = false
            }
            return
        }
        wasActive = true
        extractor.processFloat(block.samples, block.frameCount, sampleRate, level)
    }

    override fun flush() {
        extractor.reset()
        wasActive = false
    }

    override fun reset() {
        extractor.reset()
        wasActive = false
    }

    companion object {
        private const val MIN_ACTIVE_AMOUNT = 0.005f
    }
}
