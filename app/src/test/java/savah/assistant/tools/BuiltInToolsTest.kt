package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Step 1.1: the built-in tools, the JSON schema text, and the reader for call text. */
class BuiltInToolsTest {

    private val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }

    @Test fun oneToolOfEachRiskLevelExists() {
        assertEquals(setOf(RiskLevel.LOW, RiskLevel.MEDIUM, RiskLevel.HIGH), registry.specs().map { it.risk }.toSet())
        assertEquals(
            listOf("add_days", "add_to_list", "age_from_date", "ask_aloud", "ask_data", "base64_decode", "base64_encode", "battery_status", "benchmark_model", "benchmark_results", "brain_plan", "calculate", "cancel_reminder", "circle", "clear_done_tasks", "clear_list", "clear_notifications", "clear_shown_reminders", "coin_flip", "complete_task", "compose_email", "compose_sms", "compound_interest", "convert_units", "copy_text", "correct_text", "create_event", "create_note", "create_task", "daily_briefing", "days_between", "days_until", "delete_note", "delete_task", "device_info", "dial_number", "dice_roll", "dictionary_add", "dictionary_list", "dictionary_remove", "discount_price", "download_time", "echo", "electricity_cost", "extract_emails", "extract_links", "extract_numbers", "extract_phones", "find_element", "find_free_time", "find_replace", "find_words", "fix_grammar", "flashlight", "focus_plan", "forget_phrase", "fuel_cost", "generate_password", "get_time", "hash_text", "hourly_to_salary", "initials", "leap_year", "learning_forget", "learning_stats", "list_apps", "list_events", "list_phrases", "list_reminders", "list_tasks", "listen", "loan_payment", "log_note", "make_id", "media_control", "memory_status", "month_end", "network_status", "next_reminder", "notification_center", "number_base", "number_lines", "number_stats", "open_app", "open_link", "open_map", "open_settings_page", "overdue_tasks", "palindrome", "password_strength", "percent_change", "percent_of", "predict_text", "press_key", "prime_factors", "productivity_stats", "profit_margin", "quick_command", "random_pick", "read_screen", "rectangle", "remove_blank_lines", "remove_list_item", "reverse_text", "ringer_status", "roman_numeral", "run_scenarios", "savings_goal", "screen_state", "screen_tool_stats", "scroll", "search_everything", "search_notes", "set_alarm", "set_reminder", "set_timer", "set_voice_replies", "set_volume", "share_text", "shizuku_command", "show_list", "show_notification", "simple_interest", "slugify", "snooze_reminder", "sort_lines", "speak", "speech_accuracy", "speech_report", "speech_status", "speed", "spell_check", "split_bill", "stop_speaking", "storage_status", "suggest_next_task", "tap", "tap_confirmed", "tasks_due_soon", "tax_add", "tax_remove", "teach_phrase", "test_dangerous", "test_flaky", "text_stats", "text_transform", "tick_item", "time_between", "tip_amount", "title_case", "travel_time", "triangle_side", "type_text", "unique_lines", "unit_price", "update_task", "url_encode", "vibrate", "voice_out_status", "voice_stats", "voice_turn", "wait_for", "web_search", "week_agenda", "week_number", "weekday_of", "word_frequency", "workdays_between"),
            registry.specs().map { it.name }
        )
    }
    @Test fun theDangerousTestToolIsHighRiskAndNeedsConfirmation() {
        assertTrue(registry.get("test_dangerous")!!.spec.risk.needsConfirmation)
    }
    @Test fun echoRepeatsAndShouts() {
        val r = BuiltInTools.Echo.perform(mapOf("text" to "hi", "times" to 3L, "shout" to true)) as ToolResult.Success
        assertEquals("HI HI HI", r.message)
        assertEquals("hi", (BuiltInTools.Echo.perform(mapOf("text" to "hi")) as ToolResult.Success).message)
    }
    @Test fun echoThroughTheRegistryWorksEndToEnd() {
        val v = registry.validate(ToolCall("echo", mapOf("text" to "yo", "times" to 2.0))) as Validation.Valid
        val r = runBlocking { registry.get("echo")!!.execute(v.args) } as ToolResult.Success
        assertEquals("yo yo", r.message)
    }
    @Test fun getTimeFormats() {
        val t = LocalDateTime.of(2026, 12, 18, 9, 5, 7)
        assertEquals("2026-12-18T09:05:07", (BuiltInTools.GetTime.perform(emptyMap(), t) as ToolResult.Success).message)
        assertEquals("09:05:07", (BuiltInTools.GetTime.perform(mapOf("format" to "time"), t) as ToolResult.Success).message)
        assertEquals("2026-12-18", (BuiltInTools.GetTime.perform(mapOf("format" to "date"), t) as ToolResult.Success).message)
    }
    @Test fun builtInToolsRejectBadCalls() {
        assertFalse(registry.validate(ToolCall("echo", mapOf("text" to "x", "times" to 6))).isValid)
        assertFalse(registry.validate(ToolCall("get_time", mapOf("format" to "weird"))).isValid)
        assertFalse(registry.validate(ToolCall("test_dangerous")).isValid)
        assertFalse(registry.validate(ToolCall("rm_rf", mapOf("path" to "/"))).isValid)
    }

    // ---- schema text ----
    @Test fun everySchemaIsValidJsonWithTheRightShape() {
        for (spec in registry.specs()) {
            val o = JSONObject(ToolSchema.toJson(spec))
            assertEquals(spec.name, o.getString("name"))
            assertEquals(spec.risk.label, o.getString("risk"))
            assertEquals(spec.risk.needsConfirmation, o.getBoolean("needs_confirmation"))
            val p = o.getJSONObject("parameters")
            assertEquals("object", p.getString("type"))
            assertFalse(p.getBoolean("additionalProperties"))
            assertEquals(spec.args.size, p.getJSONObject("properties").length())
            assertEquals(spec.args.count { it.required }, p.getJSONArray("required").length())
        }
    }
    @Test fun schemaCarriesLimitsAndAllowedValues() {
        val props = JSONObject(ToolSchema.toJson(BuiltInTools.Echo.spec)).getJSONObject("parameters").getJSONObject("properties")
        assertEquals(1, props.getJSONObject("times").getInt("minimum")); assertEquals(5, props.getJSONObject("times").getInt("maximum"))
        assertEquals(200, props.getJSONObject("text").getInt("maxLength"))
        val fmt = JSONObject(ToolSchema.toJson(BuiltInTools.GetTime.spec)).getJSONObject("parameters").getJSONObject("properties").getJSONObject("format")
        assertEquals(3, fmt.getJSONArray("enum").length())
    }
    @Test fun schemaListIsValidJsonArray() {
        assertEquals(registry.size(), org.json.JSONArray(ToolSchema.allToJson(registry.specs())).length())
    }
    @Test fun quoteEscapesWhatJsonNeeds() {
        val nasty = "a\"b\\c\nd\te\u0001f"
        assertEquals(nasty, JSONObject("{\"v\":" + ToolSchema.quote(nasty) + "}").getString("v"))
    }
    @Test fun schemaIsStable() {
        assertEquals(ToolSchema.toJson(BuiltInTools.Echo.spec), ToolSchema.toJson(BuiltInTools.Echo.spec))
    }

    // ---- reading call text ----
    @Test fun parserReadsAGoodCall() {
        val (call, problem) = ToolCallParser.parse("""{"tool": "echo", "args": {"text": "hi", "times": 2, "shout": false}}""")
        assertNull(problem); assertNotNull(call)
        assertEquals("echo", call!!.tool); assertEquals("hi", call.args["text"]); assertEquals(false, call.args["shout"])
        assertTrue(registry.validate(call).isValid)
    }
    @Test fun parserAllowsACallWithoutArgs() {
        assertEquals(emptyMap<String, Any?>(), ToolCallParser.parse("""{"tool": "get_time"}""").first!!.args)
    }
    @Test fun parserTurnsJsonNullIntoMissing() {
        val call = ToolCallParser.parse("""{"tool": "echo", "args": {"text": null}}""").first!!
        assertNull(call.args["text"])
        assertFalse(registry.validate(call).isValid)
    }
    @Test fun parserRejectsText() {
        assertNotNull(ToolCallParser.parse("open chrome please").second)
        assertNotNull(ToolCallParser.parse("""{"args": {}}""").second)
        assertNotNull(ToolCallParser.parse("""{"tool": 5}""").second)
        assertNotNull(ToolCallParser.parse("""{"tool": "echo", "args": [1,2]}""").second)
    }
    @Test fun nestedValuesAreRejectedByTheValidator() {
        val call = ToolCallParser.parse("""{"tool": "echo", "args": {"text": {"a": 1}}}""").first!!
        assertFalse(registry.validate(call).isValid)
    }
    @Test fun describeSaysWhatWillHappen() {
        val ok = ToolCallParser.describe(registry.validate(ToolCall("test_dangerous", mapOf("label" to "x"))))
        assertTrue(ok, ok.startsWith("OK") && ok.contains("confirmation"))
        val bad = ToolCallParser.describe(registry.validate(ToolCall("nope")))
        assertTrue(bad, bad.startsWith("REJECTED") && bad.contains("Unknown tool"))
    }
}
