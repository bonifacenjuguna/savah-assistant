package savah.assistant.tools

import savah.assistant.llm.ModelBench
import kotlin.coroutines.cancellation.CancellationException

class BenchmarkModelTool(private val bench: ModelBench) : Tool {
    override val spec = ToolSpec(
        name = "benchmark_model",
        description = "Tests how fast an imported AI model runs on this phone and saves the result.",
        args = listOf(
            ArgSpec("model", ArgType.STRING, "Model file name; the first one when left out", required = false, maxLength = 80),
            ArgSpec("gpu", ArgType.BOOLEAN, "Use the graphics chip", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The result shows load time, speed and memory.",
        timeoutMs = ToolSpec.MAX_TIMEOUT_MS
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val model = (args["model"] as? String)?.takeIf { it.isNotBlank() } ?: bench.models().firstOrNull()
            ?: return ToolResult.Failure("No model yet. Import one on the Model test page.")
        return try {
            ToolResult.Success(bench.run(model, args["gpu"] == true).line())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult.Failure("The model test failed: ${e.message ?: e.javaClass.simpleName}")
        } catch (e: LinkageError) {
            ToolResult.Failure("This phone cannot load the model library.")
        } catch (e: OutOfMemoryError) {
            ToolResult.Failure("Not enough memory for that model.")
        }
    }
}
