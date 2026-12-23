package savah.assistant.tools

import savah.assistant.core.AppLog
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The tools Savah starts with: five small ones that prove the contract (one of each risk level, and one that fails on purpose) and the first real one, `open_app`
 * (see OpenAppTool.kt). The rest of the list in PROJECT_SPEC.md arrives in its own steps.
 */
object BuiltInTools {

    fun all(launcher: AppLauncher, data: DataAccess = DataAccess.Unavailable, screen: savah.assistant.screen.ScreenReader = savah.assistant.screen.ScreenReader.Unavailable, shell: savah.assistant.shizuku.Shell = savah.assistant.shizuku.Shell.Unavailable, phone: PhoneControl = PhoneControl.Unavailable, history: HistorySource = { null }, speech: savah.assistant.speech.Speech = savah.assistant.speech.Speech.Unavailable, words: savah.assistant.speech.Words? = null, voice: savah.assistant.speech.VoiceKit = savah.assistant.speech.VoiceKit.Unavailable, bench: savah.assistant.llm.ModelBench = savah.assistant.llm.ModelBench.Unavailable): List<Tool> =
        listOf(Echo, GetTime, LogNote, TestDangerous, TestFlaky(), OpenAppTool(launcher), CreateTaskTool(data), UpdateTaskTool(data), CreateNoteTool(data), SearchNotesTool(data), SetReminderTool(data), CreateEventTool(data), ListEventsTool(data), ReadScreenTool(screen), ShizukuCommandTool(shell), BatteryStatusTool(phone), StorageStatusTool(phone), NetworkStatusTool(phone), FlashlightTool(phone), SetVolumeTool(phone), MediaControlTool(phone), VibrateTool(phone), CopyTextTool(phone), OpenSettingsPageTool(phone), OpenLinkTool(phone), ListTasksTool(data), ListRemindersTool(data), CancelReminderTool(data), DeleteTaskTool(data), DeleteNoteTool(data), DailyBriefingTool(data), CalculateTool, ConvertUnitsTool, DaysBetweenTool, RandomPickTool, GeneratePasswordTool, HashTextTool, TextTransformTool, SearchEverythingTool(data), CompleteTaskTool(data), SnoozeReminderTool(data), WeekAgendaTool(data), FindFreeTimeTool(data), ProductivityStatsTool(data), ClearDoneTasksTool(data), ShowNotificationTool(phone), ShareTextTool(phone), DialNumberTool(phone), ComposeSmsTool(phone), ComposeEmailTool(phone), OpenMapTool(phone), WebSearchTool(phone), SetAlarmTool(phone), SetTimerTool(phone), ListAppsTool(phone), MemoryStatusTool(phone), ScreenStateTool(phone), DeviceInfoTool(phone), RingerStatusTool(phone), FindElementTool(screen), TapTool(screen), TapConfirmedTool(screen), TypeTextTool(screen), ScrollTool(screen), PressKeyTool(screen), WaitForTool(screen), ScreenToolStatsTool(history), ClearShownRemindersTool(data), NotificationCenterTool, ClearNoiseTool, SplitBillTool, DiscountTool, LoanPaymentTool, FuelCostTool, AddDaysTool, AgeTool, TimeBetweenTool, AverageTool, OverdueTasksTool(data), DueSoonTool(data), NextReminderTool(data), SuggestNextTaskTool(data), FocusPlanTool(data), ListenTool(speech, words), CorrectTextTool(words), DictionaryAddTool(words), DictionaryRemoveTool(words), DictionaryListTool(words), SpellCheckTool(words), FindWordsTool(words), PredictTextTool(words), TeachPhraseTool(words), ForgetPhraseTool(words), ListPhrasesTool(words), FixGrammarTool(), AddToListTool(words), ShowListTool(words), TickItemTool(words), RemoveListItemTool(words), ClearListTool(words), AskDataTool(data, words), LearningStatsTool(words), LearningForgetTool(words), SpeechStatusTool(speech), SpeechAccuracyTool(data), SpeechReportTool(data), RunScenariosTool { all(launcher, data, screen, shell, phone, history, speech, words, voice) }, SpeakTool(voice.output), StopSpeakingTool(voice.output), VoiceOutStatusTool(voice.output, voice.store), SetVoiceRepliesTool(voice.store), VoiceStatsTool(voice.store), AskAloudTool(voice.output, speech)) + QuickTools.all() + MoreQuickTools.all() + QuickCommandTool { all(launcher, data, screen, shell, phone, history, speech, words, voice) } + BrainPlanTool { all(launcher, data, screen, shell, phone, history, speech, words, voice) } + VoiceTurnTool({ all(launcher, data, screen, shell, phone, history, speech, words, voice) }, data, speech, words, voice, history) + BenchmarkModelTool(bench) + BenchmarkResultsTool(bench)

    /** LOW: repeats a text. Changes nothing. */
    object Echo : Tool {
        override val spec = ToolSpec(
            name = "echo",
            description = "Repeats a text back. Changes nothing on the phone. Used to test the tool pipeline.",
            args = listOf(
                ArgSpec("text", ArgType.STRING, "The text to repeat", maxLength = 200),
                ArgSpec("times", ArgType.INTEGER, "How many times to repeat it (1 to 5)", required = false, min = 1.0, max = 5.0),
                ArgSpec("shout", ArgType.BOOLEAN, "Write it in capital letters", required = false)
            ),
            risk = RiskLevel.LOW,
            expect = "The result message contains the text."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult = perform(args)

        internal fun perform(args: Map<String, Any?>): ToolResult {
            val text = (args["text"] as? String).orEmpty()
            val times = ((args["times"] as? Long) ?: 1L).toInt()
            val out = List(times) { if (args["shout"] == true) text.uppercase() else text }.joinToString(" ")
            return ToolResult.Success(out)
        }
    }

    /** LOW: tells the time. Changes nothing. */
    object GetTime : Tool {
        override val spec = ToolSpec(
            name = "get_time",
            description = "Tells the current date and time on the phone.",
            args = listOf(ArgSpec("format", ArgType.STRING, "How to write it", required = false, allowed = listOf("iso", "time", "date"))),
            risk = RiskLevel.LOW,
            expect = "The result message holds the current time."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult = perform(args, LocalDateTime.now())

        internal fun perform(args: Map<String, Any?>, now: LocalDateTime): ToolResult {
            val text = when (args["format"] as? String ?: "iso") {
                "time" -> now.format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                "date" -> now.format(DateTimeFormatter.ISO_LOCAL_DATE)
                else -> now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            }
            return ToolResult.Success(text)
        }
    }

    /** MEDIUM: writes one line to Savah's own log. The only side effect is that line. */
    object LogNote : Tool {
        override val spec = ToolSpec(
            name = "log_note",
            description = "Writes a note into Savah's own log (Dev Console). Medium risk, so it is logged prominently.",
            args = listOf(ArgSpec("text", ArgType.STRING, "The note", maxLength = 200)),
            risk = RiskLevel.MEDIUM,
            expect = "A line with the note appears in the Dev Console."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult {
            AppLog.w("Tool", "log_note: ${(args["text"] as? String).orEmpty()}")
            return ToolResult.Success("Noted.")
        }
    }

    /**
     * HIGH: a test tool that does nothing at all. It exists so the confirmation gate (Step 1.3) has something to guard.
     * Even if it were run by mistake, it would only say so.
     */
    object TestDangerous : Tool {
        override val spec = ToolSpec(
            name = "test_dangerous",
            description = "Test tool that pretends to be dangerous. Does nothing. Used to prove that high-risk tools need a confirmation.",
            args = listOf(ArgSpec("label", ArgType.STRING, "A name for this pretend action", maxLength = 60)),
            risk = RiskLevel.HIGH,
            expect = "Nothing changes."
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult =
            ToolResult.Success("Pretended to run '${(args["label"] as? String).orEmpty()}'. Nothing was changed.")
    }

    /**
     * LOW: a test tool that fails its first tries on purpose, so the retries in the log can be seen (Step 1.4).
     * It changes nothing. Tries that come within 3 seconds of each other count as one call; after a pause it starts again.
     */
    class TestFlaky : Tool {
        internal var clock: () -> Long = System::currentTimeMillis
        private var tries = 0
        private var lastTry = 0L

        override val spec = ToolSpec(
            name = "test_flaky",
            description = "Test tool that fails its first tries on purpose, then works. Does nothing else. Used to show retries in the log.",
            args = listOf(ArgSpec("fail_first", ArgType.INTEGER, "How many tries fail before it works (0 to 5, default 1)", required = false, min = 0.0, max = 5.0)),
            risk = RiskLevel.LOW,
            expect = "It says it worked after the planned number of failures.",
            retries = 2
        )

        override suspend fun execute(args: Map<String, Any?>): ToolResult {
            val now = clock()
            if (now - lastTry > 3_000) tries = 0
            lastTry = now
            val failFirst = ((args["fail_first"] as? Long) ?: 1L).toInt()
            tries++
            val thisTry = tries
            if (thisTry <= failFirst) return ToolResult.Failure("Planned failure $thisTry of $failFirst.", retryable = true)
            tries = 0
            return ToolResult.Success("Worked on try $thisTry.")
        }
    }
}
