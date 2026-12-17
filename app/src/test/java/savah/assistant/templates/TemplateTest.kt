package savah.assistant.templates

import savah.assistant.backup.SvxCodec
import savah.assistant.backup.BackupContent
import savah.assistant.backup.BackupKind
import savah.assistant.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TemplateTest {
    private val pkg = "com.example.app"

    /** Fills every blank with something sensible, the way a person would. */
    private fun fill(t: FlowTemplate) = t.slots.associate { it.key to (if (it.kind == SlotKind.APP) pkg else it.default) }

    @Test fun `built-in ids are unique and text is filled in`() {
        val all = BuiltInTemplates.all
        assertEquals(all.size, all.map { it.id }.toSet().size)
        all.forEach { t ->
            assertTrue(t.id, t.name.isNotBlank() && t.tagline.isNotBlank() && t.description.length > 30)
            assertEquals(t.id, t.source, TemplateSource.BUILT_IN)
        }
        assertTrue(all.size >= 15)
        assertTrue(all.any { it.featured })
    }

    @Test fun `every blank is declared and every declared blank is used`() {
        BuiltInTemplates.all.forEach { t ->
            assertTrue("${t.id} has undeclared blanks ${t.undeclaredTokens()}", t.undeclaredTokens().isEmpty())
            assertEquals(t.id, t.slots.map { it.key }.toSet().size, t.slots.size)
            val used = LinkedHashSet<String>()
            t.flow.mapText { s -> FlowTemplate.TOKEN.findAll(s).forEach { used += it.groupValues[1] }; s }
            t.slots.forEach { assertTrue("${t.id}: blank ${it.key} is never used", it.key in used) }
        }
    }

    @Test fun `filled in, no built-in leaves a blank behind and none has a blocking problem except places`() {
        BuiltInTemplates.all.forEach { t ->
            val values = fill(t)
            assertNull("${t.id}: ${t.check(values)}", t.check(values))
            val w = t.instantiate(values, "new-id")
            assertFalse(t.id, w.toJson().toString().contains("[["))
            val blocking = w.graph!!.issues(w, setOf(pkg)).filter { it.blocking }
            val place = w.graph!!.trigger()!!.trigger.let { it == TriggerType.LOCATION_ARRIVE || it == TriggerType.LOCATION_LEAVE }
            if (place) assertTrue("${t.id} should only ask for the place", blocking.size == 1 && blocking.first().message.contains("place"))
            else assertTrue("${t.id}: " + blocking.joinToString { it.message }, blocking.isEmpty())
        }
    }

    @Test fun `a new flow is switched off, fresh and shares nothing with the template`() {
        val t = BuiltInTemplates.byId("builtin.launch-shot")!!
        val a = t.instantiate(fill(t), "id-a"); val b = t.instantiate(fill(t), "id-b", "My name")
        assertEquals("id-a", a.id); assertFalse(a.enabled); assertFalse(a.guarded); assertFalse(a.favorite)
        assertEquals("My name", b.name)
        assertTrue(a.graph!!.nodes.map { it.id }.intersect(b.graph!!.nodes.map { it.id }.toSet()).isEmpty())
        assertEquals(pkg, a.graph!!.nodes.first { it.step?.action == ActionType.LAUNCH_APP }.step!!.target)
        assertTrue(a.graph!!.edges.all { e -> a.graph!!.node(e.from) != null && a.graph!!.node(e.to) != null })
    }

    @Test fun `check explains what is missing`() {
        val t = BuiltInTemplates.byId("builtin.two-step-tap")!!
        assertNotNull(t.check(emptyMap()))                                 // the app has no default
        val ok = fill(t)
        assertNull(t.check(ok))
        assertTrue(t.check(ok + ("pause" to "soon"))!!.contains("whole number"))
        assertTrue(t.check(ok + ("pause" to "-5"))!!.contains("between"))
        assertTrue(t.check(ok + ("first" to "  "))!!.contains("Fill in"))
    }

    @Test fun `needs are worked out from what the flow does`() {
        val shot = BuiltInTemplates.byId("builtin.launch-shot")!!.needs()
        assertTrue(Need.CAPTURE in shot && Need.AUTOMATION in shot && Need.ACCESSIBILITY !in shot)
        val dismiss = BuiltInTemplates.byId("builtin.dismiss-dialog")!!.needs()
        assertTrue(Need.ACCESSIBILITY in dismiss && Need.SUPPORTED_APP in dismiss)
        assertTrue(Need.LOCATION in BuiltInTemplates.byId("builtin.arrive-open")!!.needs())
        assertFalse(Need.ACCESSIBILITY in BuiltInTemplates.byId("builtin.charge-note")!!.needs())
    }

    @Test fun `outline reads in plain words`() {
        val t = BuiltInTemplates.byId("builtin.dismiss-dialog")!!
        val lines = TemplateText.outline(t.instantiate(fill(t), "x"))
        assertEquals("When you tap Run", lines.first())
        assertTrue(lines.any { it.startsWith("If ") && it.contains("Not now") })
        assertTrue(lines.any { it.trim() == "Tap \"Not now\"" })
        assertTrue(TemplateText.outline(BuiltInTemplates.byId("builtin.charge-note")!!.instantiate(fill(BuiltInTemplates.byId("builtin.charge-note")!!), "x")).first().contains("charger"))
    }

    @Test fun `template json round trips`() {
        val t = BuiltInTemplates.byId("builtin.check-number")!!.copy(source = TemplateSource.MINE, author = "Ada")
        val back = JSONObject(t.toJson().toString()).toTemplate(TemplateSource.MINE, "fallback")
        assertEquals(t.id, back.id); assertEquals(t.slots, back.slots); assertEquals(t.category, back.category)
        assertEquals(t.difficulty, back.difficulty); assertEquals("Ada", back.author); assertEquals(t.tags, back.tags)
        assertEquals(t.flow.graph!!.nodes.size, back.flow.graph!!.nodes.size)
    }

    @Test fun `a plain flow opens as a template with no blanks`() {
        val w = Workflow("w1", "Plain", description = "Does a thing", steps = listOf(Step(ActionType.HOME)))
        val t = w.toJson().toTemplate(TemplateSource.IMPORTED, "imp.w1")
        assertEquals("imp.w1", t.id); assertEquals("Plain", t.name); assertTrue(t.slots.isEmpty())
        assertEquals(TemplateCategory.CUSTOM, t.category); assertEquals("Does a thing", t.tagline)
    }

    @Test fun `a slot with a bad key is dropped when reading`() {
        val o = BuiltInTemplates.byId("builtin.launch-shot")!!.toJson()
        o.getJSONObject("template").getJSONArray("slots").getJSONObject(0).put("key", "Bad Key!")
        assertTrue(o.toTemplate(TemplateSource.IMPORTED, "x").slots.isEmpty())
    }

    @Test fun `undeclared blanks are found`() {
        val t = BuiltInTemplates.byId("builtin.launch-shot")!!.copy(slots = emptyList())
        assertEquals(setOf("app"), t.undeclaredTokens())
    }

    @Test fun `templates travel inside a normal svx file`() {
        val list = listOf(BuiltInTemplates.byId("builtin.launch-shot")!!, BuiltInTemplates.byId("builtin.charge-note")!!)
        val bytes = SvxCodec.build(BackupContent(BackupKind.FLOWS, list.map { it.toJson().toString() }, emptyMap()), "0.0.4", 1_700_000_000_000)
        val parsed = SvxCodec.read(bytes)
        assertEquals(2, parsed.flows.size)
        val back = parsed.flows.map { JSONObject(it.json).toTemplate(TemplateSource.IMPORTED, it.id) }
        assertEquals(list.map { it.name }, back.map { it.name })
        assertEquals(list.map { it.slots }, back.map { it.slots })
    }

    @Test fun `several templates in one file each keep their own id`() {
        val a = BuiltInTemplates.byId("builtin.launch-shot")!!.copy(id = "mine.aaa", source = TemplateSource.MINE)
        val b = BuiltInTemplates.byId("builtin.charge-note")!!.copy(id = "mine.bbb", source = TemplateSource.MINE)
        val bytes = SvxCodec.build(BackupContent(BackupKind.FLOWS, listOf(a, b).map { it.toJson().toString() }, emptyMap()), "0.0.4", 1_700_000_000_000)
        val parsed = SvxCodec.read(bytes)
        assertEquals(listOf("mine.aaa", "mine.bbb"), parsed.flows.map { it.id })
        assertEquals(listOf("mine.aaa", "mine.bbb"), parsed.flows.map { JSONObject(it.json).toTemplate(TemplateSource.MINE, "x").id })
    }

    @Test fun `making a template from a flow turns the app into a blank`() {
        val w = Workflow("w1", "Mine", targetPackage = "com.a.b", steps = listOf(Step(ActionType.LAUNCH_APP, "com.a.b"), Step(ActionType.CLICK, "Go")), favorite = true, guarded = true, folder = "F")
        val t = TemplateTools.fromFlow(w, "Mine", "A tagline", TemplateCategory.ROUTINE, "Ada", blankOutApp = true)
        assertTrue(t.id.startsWith("mine.")); assertEquals(listOf("app"), t.slots.map { it.key }); assertEquals("com.a.b", t.slots.single().default)
        assertEquals(TemplateSource.MINE, t.source); assertFalse(t.flow.guarded); assertFalse(t.flow.favorite); assertEquals("", t.flow.folder)
        val made = t.instantiate(mapOf("app" to "com.x.y"), "n")
        assertEquals("com.x.y", made.targetPackage); assertEquals("com.x.y", made.steps.first().target); assertEquals("Go", made.steps[1].target)
        val kept = TemplateTools.fromFlow(w, "Mine", "", TemplateCategory.CUSTOM, "", blankOutApp = false)
        assertTrue(kept.slots.isEmpty()); assertEquals("com.a.b", kept.instantiate(emptyMap(), "n").targetPackage)
    }

    @Test fun `search needs every word and looks at tags and category`() {
        val all = BuiltInTemplates.all
        assertEquals(all.size, TemplateTools.search(all, "  ").size)
        assertTrue(TemplateTools.search(all, "charger").any { it.id == "builtin.charge-note" })
        assertTrue(TemplateTools.search(all, "bluetooth launch").any { it.id == "builtin.bt-open" })
        assertTrue(TemplateTools.search(all, "screenshot zzzz").isEmpty())
        assertTrue(TemplateTools.search(all, "CAPTURE").any { it.category == TemplateCategory.CAPTURE })
    }
}
