package savah.assistant.templates

import savah.assistant.core.Workflow
import java.util.UUID

/** Pure helpers for finding templates and making them from flows. No Android classes, so they are unit-tested. */
object TemplateTools {
    /** Search over name, tagline, description, tags and category. Every word must match somewhere. */
    fun search(list: List<FlowTemplate>, query: String): List<FlowTemplate> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return list
        return list.filter { t ->
            val hay = (t.name + " " + t.tagline + " " + t.description + " " + t.tags.joinToString(" ") + " " + t.category.label).lowercase()
            words.all { it in hay }
        }
    }

    /** Turns a flow the person already has into a template. The target app becomes a blank, so the template can be reused for another app. */
    fun fromFlow(w: Workflow, name: String, tagline: String, category: TemplateCategory, author: String, blankOutApp: Boolean): FlowTemplate {
        val slots = ArrayList<TemplateSlot>()
        var flow = w.copy(id = "template", enabled = false, createdAt = 0L, modifiedAt = 0L, guarded = false, favorite = false, folder = "", name = name.trim().take(60), script = w.script?.withoutGrants())
        val pkg = w.targetPackage
        if (blankOutApp && pkg.isNotBlank()) {
            slots += TemplateSlot("app", "App", SlotKind.APP, "The app this flow works with", pkg)
            flow = flow.mapText { if (it == pkg) "[[app]]" else it }
        }
        return FlowTemplate(
            id = "mine." + UUID.randomUUID().toString().take(12), name = name.trim().take(60).ifBlank { w.name },
            tagline = tagline.trim().take(120), description = w.description.take(600), category = category, flow = flow, slots = slots,
            tags = w.tags.take(8), difficulty = Difficulty.MEDIUM, source = TemplateSource.MINE, author = author.trim().take(60).ifBlank { "Me" },
            createdAt = System.currentTimeMillis()
        )
    }
}
