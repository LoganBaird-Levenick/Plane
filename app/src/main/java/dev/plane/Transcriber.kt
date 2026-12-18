package dev.plane

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.*

/** Thread-confined. Input is shared with the duplex uplink, never recorded to disk. */
internal class Transcriber(assets: AssetManager) : AutoCloseable {
    private val recognizer = OnlineRecognizer(assets, OnlineRecognizerConfig(
        modelConfig = OnlineModelConfig(
            transducer = OnlineTransducerModelConfig(
                "english/encoder-epoch-99-avg-1.int8.onnx",
                "english/decoder-epoch-99-avg-1.onnx",
                "english/joiner-epoch-99-avg-1.int8.onnx"
            ),
            tokens = "english/tokens.txt", numThreads = 2
        ),
        endpointConfig = EndpointConfig(rule2 = EndpointRule(true, 0.55f, 0f))
    ))
    private val stream = recognizer.createStream()
    fun ingest(pcm: ShortArray, count: Int, onWords: (String, Boolean) -> Unit) {
        stream.acceptWaveform(FloatArray(count) { pcm[it] / 32768f }, 16000)
        while (recognizer.isReady(stream)) {
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim().lowercase()
            val end = recognizer.isEndpoint(stream)
            onWords(text, end)
            if (end) recognizer.reset(stream)
        }
    }
    override fun close() {
        stream.release()
        recognizer.release()
    }
}
