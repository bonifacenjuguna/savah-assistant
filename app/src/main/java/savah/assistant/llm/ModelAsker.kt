package savah.assistant.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.tool

/**
 * The replaceable part: turns a request into an action with whichever model is loaded. Tool-calling models get the tools
 * the native way, other models are asked in text. Call from a background thread; loading and asking block.
 */
class ModelAsker(private val name: String, modelPath: String, cacheDir: String) : AutoCloseable {
    private val engine = Engine(EngineConfig(modelPath = modelPath, backend = Backend.CPU(), cacheDir = cacheDir))
    private val callsTools = name.lowercase().let { "function" in it || "mobile" in it }

    init {
        engine.initialize()
    }

    /** A fresh conversation each time, so one answer cannot colour the next. */
    fun ask(command: String): AccuracyTest.Answer {
        val sampler = SamplerConfig(topK = 1, topP = 0.95, temperature = 0.1)
        if (!callsTools) {
            return engine.createConversation(ConversationConfig(samplerConfig = sampler)).use {
                val reply = it.sendMessage(AccuracyTest.textPrompt(command)).toString()
                AccuracyTest.parse(reply).also { a -> a.raw = reply }
            }
        }
        val config = ConversationConfig(
            systemInstruction = Contents.of("You are a model that can do function calling with the following functions"),
            tools = AccuracyTest.tools.map { tool(Declared(it)) },
            samplerConfig = sampler,
            automaticToolCalling = false,
        )
        return engine.createConversation(config).use { chat ->
            val message = chat.sendMessage(command)
            val call = message.toolCalls.firstOrNull()
            AccuracyTest.Answer(call?.name, call?.arguments?.values?.joinToString(" ") { plain(it) }.orEmpty())
                .also { it.raw = message.toString() }
        }
    }

    override fun close() = engine.close()

    /** Numbers can arrive as 600.0. */
    private fun plain(v: Any?): String = if (v is Number && v.toDouble() == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    /** Describes a tool to the model. Nothing is ever run from here. */
    private class Declared(private val info: AccuracyTest.ToolInfo) : OpenApiTool {
        override fun getToolDescriptionJsonString() = AccuracyTest.schema(info)
        override fun execute(paramsJsonString: String) = "{}"
    }
}
