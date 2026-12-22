package savah.assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import savah.assistant.tools.*

private data class Field(val key: String, val label: String, val number: Boolean = true)
private data class Card(val title: String, val tool: String, val fields: List<Field> = emptyList())

private val CARDS = listOf(
    "Right now" to listOf(Card("What should I do next?", "suggest_next_task"), Card("Daily briefing", "daily_briefing"), Card("Next reminder", "next_reminder"), Card("Overdue tasks", "overdue_tasks")),
    "Focus" to listOf(Card("Plan my focus time", "focus_plan", listOf(Field("minutes", "Minutes you have")))),
    "Money" to listOf(
        Card("Split a bill", "split_bill", listOf(Field("total", "Bill"), Field("people", "People"), Field("tip_percent", "Tip %"))),
        Card("Discount", "discount_price", listOf(Field("price", "Price"), Field("percent", "Discount %"))),
        Card("Loan payment", "loan_payment", listOf(Field("amount", "Amount"), Field("yearly_rate", "Interest % a year"), Field("months", "Months"))),
        Card("Fuel cost", "fuel_cost", listOf(Field("km", "Km"), Field("litres_per_100km", "Litres per 100 km"), Field("price_per_litre", "Price a litre")))
    ),
    "Quick maths" to listOf(
        Card("Percent of", "percent_of", listOf(Field("part", "Part"), Field("whole", "Whole"))),
        Card("Percent change", "percent_change", listOf(Field("from", "From"), Field("to", "To"))),
        Card("Compound interest", "compound_interest", listOf(Field("amount", "Amount"), Field("yearly_rate", "Yearly rate"), Field("months", "Months"))),
        Card("Savings goal", "savings_goal", listOf(Field("goal", "Goal"), Field("monthly", "Monthly"))),
        Card("Number stats", "number_stats", listOf(Field("numbers", "Numbers", false))),
        Card("Prime factors", "prime_factors", listOf(Field("number", "Number"))),
        Card("Number base", "number_base", listOf(Field("number", "Number"))),
        Card("Roman numeral", "roman_numeral", listOf(Field("number", "Number")))
    ),
    "Text tools" to listOf(
        Card("Text stats", "text_stats", listOf(Field("text", "Text", false))),
        Card("Extract links", "extract_links", listOf(Field("text", "Text", false))),
        Card("Extract emails", "extract_emails", listOf(Field("text", "Text", false))),
        Card("Sort lines", "sort_lines", listOf(Field("text", "Text", false))),
        Card("Unique lines", "unique_lines", listOf(Field("text", "Text", false))),
        Card("Find replace", "find_replace", listOf(Field("text", "Text", false), Field("find", "Find", false), Field("replace", "Replace", false))),
        Card("Base64 encode", "base64_encode", listOf(Field("text", "Text", false))),
        Card("Base64 decode", "base64_decode", listOf(Field("text", "Text", false))),
        Card("Url encode", "url_encode", listOf(Field("text", "Text", false))),
        Card("Make id", "make_id")
    ),
    "Calendar maths" to listOf(
        Card("Weekday of", "weekday_of", listOf(Field("date", "Date", false))),
        Card("Workdays between", "workdays_between", listOf(Field("start", "Start", false), Field("end", "End", false)))
    ),
    "Dates and numbers" to listOf(
        Card("Add days to a date", "add_days", listOf(Field("date", "Date (2026-12-31)", false), Field("days", "Days", false))),
        Card("Age", "age_from_date", listOf(Field("birth_date", "Birth date (1990-05-20)", false))),
        Card("Time between", "time_between", listOf(Field("start", "From (09:15)", false), Field("end", "To (17:40)", false))),
        Card("Number stats", "number_stats", listOf(Field("numbers", "Numbers", false)))
    )
)

/** A friendly face for the tools: fill in the boxes, tap, read the answer. Runs go through ToolRunner, so they show in History. */
@Composable
fun ToolboxScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val registry = remember { Tools.get(ctx) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var answer by rememberSaveable { mutableStateOf("") }
    var values by remember { mutableStateOf(mapOf<String, String>()) }

    fun run(card: Card) {
        val args = card.fields.mapNotNull { f ->
            val text = values[card.tool + f.key]?.trim().orEmpty()
            val value: Any = if (f.key == "date" || !(f.number || f.key == "days")) text
                else text.toLongOrNull() ?: text.replace(',', '.').toDoubleOrNull() ?: text
            if (text.isEmpty()) null else f.key to value
        }.toMap()
        answer = "Working..."
        scope.launch {
            answer = withContext(Dispatchers.Default) { ToolRunner.run(registry, ToolCall(card.tool, args), recorder = ActionLogs.get(ctx)).text() }
                .replace(Regex(" \\(\\d+ ms\\)"), "")
        }
    }

    Column(Modifier.fillMaxSize()) {
        AvTopBar("Toolbox", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            CARDS.forEach { (head, cards) ->
                SectionHeader(head, Modifier.padding(top = 12.dp, bottom = 4.dp))
                Group {
                    cards.forEach { card ->
                        ListRow(card.title, onClick = {
                            open = if (open == card.tool) null else card.tool
                            answer = ""
                            if (open != null && card.fields.isEmpty()) run(card)
                        })
                        if (open == card.tool) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            card.fields.forEach { f ->
                                OutlinedTextField(
                                    values[card.tool + f.key].orEmpty(), { values = values + (card.tool + f.key to it.take(200)) },
                                    Modifier.fillMaxWidth(), label = { Text(f.label) }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = if (f.number) KeyboardType.Decimal else KeyboardType.Text)
                                )
                            }
                            if (card.fields.isNotEmpty()) PrimaryButton("Work it out", Modifier.fillMaxWidth().padding(top = 8.dp)) { run(card) }
                            if (answer.isNotEmpty()) {
                                Text(answer, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { clipboard.setText(AnnotatedString(answer)) }) { Text("Copy") }
                            }
                        }
                        RowDivider()
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
