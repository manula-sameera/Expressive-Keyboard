package com.expressive.keyboard.ort

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.expressive.keyboard.GrammarModel
import com.expressive.keyboard.GrammarScores
import java.nio.LongBuffer

/**
 * Модель исправления грамматики (T5: кодировщик 8 слоёв, декодер 3 слоя, веса 4 бита) через ONNX Runtime.
 * Загружается отдельным загрузчиком классов, как OrtMaskModel. Вызывать из одного потока.
 */
class OrtGrammarModel(encoderPath: String, decoderPath: String) : GrammarModel {
    private val env = OrtEnvironment.getEnvironment()
    private val encoder = open(encoderPath)
    private val decoder = try {
        open(decoderPath)
    } catch (e: Throwable) {
        encoder.close()
        throw e
    }

    /** Результат кодировщика для последнего предложения: декодер спрашивают о нём несколько раз. */
    private var lastSrc: IntArray? = null
    private var encoded: OrtSession.Result? = null

    private fun open(path: String): OrtSession = OrtSession.SessionOptions().use { o ->
        o.setIntraOpNumThreads(1)
        o.setInterOpNumThreads(1)
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        // без арены и шаблонов памяти — иначе память процесса растёт и система убивает клавиатуру
        o.setCPUArenaAllocator(false)
        o.setMemoryPatternOptimization(false)
        env.createSession(path, o)
    }

    private fun tensor(a: LongArray, vararg shape: Long) = OnnxTensor.createTensor(env, LongBuffer.wrap(a), shape)

    private fun encode(src: IntArray): OnnxTensor {
        if (lastSrc?.contentEquals(src) != true) {
            encoded?.close()
            encoded = null
            lastSrc = null
            encoded = tensor(LongArray(src.size) { src[it].toLong() }, 1L, src.size.toLong()).use { encoder.run(mapOf("src" to it)) }
            lastSrc = src
        }
        return encoded!![0] as OnnxTensor
    }

    override fun score(src: IntArray, decs: Array<IntArray>, start: Int): GrammarScores {
        val mem = encode(src)
        val len = decs[0].size
        val flat = LongArray(decs.size * len) { decs[it / len][it % len].toLong() }
        return tensor(flat, decs.size.toLong(), len.toLong()).use { dec ->
            tensor(longArrayOf(start.toLong()), 1L).use { st ->
                decoder.run(mapOf("mem" to mem, "dec" to dec, "start" to st)).use { r ->
                    fun out(name: String): Any = r.get(name).get().value
                    @Suppress("UNCHECKED_CAST")
                    GrammarScores(
                        (out("top") as Array<LongArray>).let { t -> Array(t.size) { i -> IntArray(t[i].size) { t[i][it].toInt() } } },
                        out("top_lp") as Array<FloatArray>,
                        out("dec_lp") as Array<FloatArray>
                    )
                }
            }
        }
    }

    override fun close() {
        encoded?.close()
        encoded = null
        encoder.close()
        decoder.close()
    }
}
