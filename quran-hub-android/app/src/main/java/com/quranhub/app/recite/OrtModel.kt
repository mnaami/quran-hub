package com.quranhub.app.recite

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Tilawa's streaming Zipformer-CTC model on ONNX Runtime for Android (CPU). */
class OrtModel(file: File, private val manifest: ModelManifest, threads: Int = 2) : StreamingModel, Closeable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(file.absolutePath, OrtSession.SessionOptions().apply {
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        setIntraOpNumThreads(threads)
    })
    private val xShape = longArrayOf(1, manifest.window.toLong(), manifest.mels.toLong())

    override fun run(x: FloatArray, states: List<Any>): StreamingModel.Output {
        val inputs = HashMap<String, OnnxTensor>(manifest.states.size + 1)
        try {
            inputs["x"] = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), xShape)
            manifest.states.forEachIndexed { i, s ->
                inputs[s.name] = when (val v = states[i]) {
                    is FloatArray -> OnnxTensor.createTensor(env, FloatBuffer.wrap(v), s.shape)
                    is LongArray -> OnnxTensor.createTensor(env, LongBuffer.wrap(v), s.shape)
                    else -> error("state ${s.name}")
                }
            }
            session.run(inputs).use { result ->
                val lp = (result.get("log_probs").get() as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
                val next = manifest.states.map { s ->
                    val t = result.get("new_${s.name}").get() as OnnxTensor
                    if (s.isLong) t.longBuffer.let { b -> LongArray(b.remaining()).also { b.get(it) } }
                    else t.floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
                }
                return StreamingModel.Output(lp, next)
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()
}
