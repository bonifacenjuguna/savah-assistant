package savah.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import savah.assistant.script.ProblemLevel
import savah.assistant.script.ScriptApi
import savah.assistant.script.ScriptLexer
import savah.assistant.script.ScriptProblem
import savah.assistant.script.ScriptScan
import savah.assistant.script.ScriptText
import savah.assistant.script.Tok
import savah.assistant.script.Token

/** The colours of the code. They come from the app's theme, so the editor looks right in light, dark and AMOLED. */
class ScriptSyntaxColors(
    val text: Color, val keyword: Color, val constant: Color, val string: Color, val number: Color,
    val comment: Color, val api: Color, val call: Color, val punct: Color, val error: Color
)

@Composable
fun rememberScriptSyntaxColors(): ScriptSyntaxColors {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    return remember(cs, mode) {
        ScriptSyntaxColors(
            text = cs.onSurface, keyword = cs.primary, constant = cs.tertiary, string = Semantic.ok(mode), number = Semantic.warn(mode),
            comment = cs.onSurfaceVariant.copy(alpha = 0.72f), api = cs.tertiary, call = cs.onSurface, punct = cs.onSurfaceVariant,
            error = Semantic.danger(mode)
        )
    }
}

/** Colours the code. Offsets are never changed, so the cursor and selection stay where they are. */
fun highlightScript(src: String, c: ScriptSyntaxColors): AnnotatedString {
    val toks = ScriptLexer.lex(src)
    fun nextSig(i: Int): Token? {
        var j = i + 1
        while (j < toks.size) { if (toks[j].kind != Tok.SPACE && toks[j].kind != Tok.COMMENT) return toks[j]; j++ }
        return null
    }
    fun prevSig(i: Int): Token? {
        var j = i - 1
        while (j >= 0) { if (toks[j].kind != Tok.SPACE && toks[j].kind != Tok.COMMENT) return toks[j]; j-- }
        return null
    }
    fun tx(t: Token) = src.substring(t.start, t.end)
    return buildAnnotatedString {
        append(src)
        for (i in toks.indices) {
            val t = toks[i]
            val style: SpanStyle? = when (t.kind) {
                Tok.KEYWORD -> SpanStyle(color = c.keyword, fontWeight = FontWeight.Medium)
                Tok.CONSTANT -> SpanStyle(color = c.constant)
                Tok.STRING, Tok.TEMPLATE, Tok.REGEX -> SpanStyle(color = c.string)
                Tok.NUMBER -> SpanStyle(color = c.number)
                Tok.COMMENT -> SpanStyle(color = c.comment, fontStyle = FontStyle.Italic)
                Tok.PUNCT -> SpanStyle(color = c.punct)
                Tok.IDENT -> {
                    val name = tx(t)
                    val nx = nextSig(i)
                    val pv = prevSig(i)
                    val afterDot = pv != null && pv.kind == Tok.PUNCT && tx(pv) == "."
                    val dotNext = nx != null && nx.kind == Tok.PUNCT && tx(nx) == "."
                    when {
                        !afterDot && dotNext && name in ScriptApi.owners -> SpanStyle(color = c.api, fontWeight = FontWeight.Bold)
                        nx != null && nx.kind == Tok.PUNCT && tx(nx) == "(" -> SpanStyle(color = c.call, fontWeight = FontWeight.Medium)
                        else -> null
                    }
                }
                Tok.SPACE -> null
            }
            if (style != null) addStyle(style, t.start, t.end)
        }
        // names that are not part of the Savah API are underlined where they are used
        val starts = ScriptText.lineStarts(src)
        for (u in ScriptScan.analyze(src).unknown) {
            if (u.line < 1 || u.line > starts.size) continue
            val from = starts[u.line - 1] + u.column - 1
            val to = (from + u.name.length).coerceAtMost(src.length)
            if (from in 0 until to) addStyle(SpanStyle(color = c.error, textDecoration = TextDecoration.Underline), from, to)
        }
    }
}

/**
 * The code editor: line numbers that can carry breakpoints, colours, a highlighted current line, and marks on lines with a problem
 * or where a paused run is stopped. Lines never wrap; long ones scroll sideways, which keeps every line number true.
 */
@Composable
fun ScriptCodeEditor(
    state: ScriptEditorState,
    fontSp: Int,
    problems: List<ScriptProblem>,
    pausedLine: Int,
    focus: FocusRequester,
    onGutterTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val mode = themeMode()
    val colors = rememberScriptSyntaxColors()
    val density = LocalDensity.current
    val value = state.value
    val style = remember(fontSp, colors) { TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSp.sp, lineHeight = (fontSp * 1.55f).sp, color = colors.text) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val tap by rememberUpdatedState(onGutterTap)
    val lineCount = remember(value.text) { ScriptText.lineCount(value.text) }
    val cursorLine = remember(value.selection.end, value.text) { value.text.take(value.selection.end.coerceIn(0, value.text.length)).count { it == '\n' } + 1 }
    val gutterW = if (lineCount >= 1000) 56.dp else 46.dp
    val padTop = 8.dp
    val padPx = with(density) { padTop.toPx() }
    val errorLines = remember(problems) { problems.filter { it.level == ProblemLevel.ERROR && it.line > 0 }.map { it.line }.toSet() }
    val warnLines = remember(problems) { problems.filter { it.level == ProblemLevel.WARNING && it.line > 0 }.map { it.line }.toSet() }
    val breakpoints = state.breakpoints
    val danger = Semantic.danger(mode)
    val warn = Semantic.warn(mode)

    val gutter = remember(lineCount, errorLines, warnLines, breakpoints, pausedLine, cursorLine, cs, danger, warn) {
        buildAnnotatedString {
            for (n in 1..lineCount) {
                val start = length
                append(n.toString())
                val end = length
                when {
                    n == pausedLine -> addStyle(SpanStyle(color = cs.onPrimary, background = cs.primary, fontWeight = FontWeight.Bold), start, end)
                    n in breakpoints -> addStyle(SpanStyle(color = Color.White, background = AvoRed, fontWeight = FontWeight.Bold), start, end)
                    n in errorLines -> addStyle(SpanStyle(color = danger, fontWeight = FontWeight.Bold), start, end)
                    n in warnLines -> addStyle(SpanStyle(color = warn, fontWeight = FontWeight.Bold), start, end)
                    n == cursorLine -> addStyle(SpanStyle(color = cs.onSurface), start, end)
                    else -> addStyle(SpanStyle(color = cs.onSurfaceVariant.copy(alpha = 0.55f)), start, end)
                }
                if (n < lineCount) append('\n')
            }
        }
    }
    val transform = remember(colors) {
        object : VisualTransformation {
            override fun filter(text: AnnotatedString): TransformedText = TransformedText(highlightScript(text.text, colors), OffsetMapping.Identity)
        }
    }

    // keep a paused line, or a line asked for, in view
    LaunchedEffect(pausedLine, layout) {
        val l = layout
        if (pausedLine > 0 && l != null && pausedLine <= l.lineCount) vScroll.animateScrollTo((l.getLineTop(pausedLine - 1) + padPx - 160f).toInt().coerceAtLeast(0))
    }
    LaunchedEffect(state.revealTick) {
        val l = layout
        val line = state.revealLine
        if (state.revealTick > 0 && l != null && line in 1..l.lineCount) vScroll.animateScrollTo((l.getLineTop(line - 1) + padPx - 160f).toInt().coerceAtLeast(0))
    }

    Box(modifier.background(cs.surface).onSizeChanged { viewport = it }) {
        val minH = with(density) { viewport.height.toDp() }
        val minW = with(density) { viewport.width.toDp() } - gutterW
        Box(Modifier.fillMaxSize().verticalScroll(vScroll)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = minH).drawBehind {
                    val l = layout ?: return@drawBehind
                    fun band(line: Int, color: Color) {
                        if (line < 1 || line > l.lineCount) return
                        val top = l.getLineTop(line - 1) + padPx
                        val bottom = l.getLineBottom(line - 1) + padPx
                        drawRect(color, Offset(0f, top), Size(size.width, bottom - top))
                    }
                    for (e in errorLines) band(e, danger.copy(alpha = 0.10f))
                    band(cursorLine, cs.primary.copy(alpha = 0.07f))
                    if (pausedLine > 0) band(pausedLine, warn.copy(alpha = 0.22f))
                }
            ) {
                Text(
                    gutter,
                    style = style.copy(textAlign = TextAlign.End),
                    modifier = Modifier.width(gutterW).background(cs.surfaceContainerLow).padding(top = padTop, end = 8.dp, bottom = 160.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { off ->
                                val l = layout
                                if (l != null && l.lineCount > 0) tap(l.getLineForVerticalPosition((off.y - padPx).coerceAtLeast(0f)) + 1)
                            }
                        }
                )
                Box(Modifier.weight(1f).horizontalScroll(hScroll)) {
                    BasicTextField(
                        value = value,
                        onValueChange = { state.onChange(it) },
                        textStyle = style,
                        cursorBrush = SolidColor(cs.primary),
                        visualTransformation = transform,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii),
                        onTextLayout = { layout = it },
                        modifier = Modifier.focusRequester(focus).widthIn(min = minW.coerceAtLeast(120.dp)).padding(start = 8.dp, top = padTop, end = 32.dp, bottom = 160.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(8.dp))
            .background(if (accent) cs.primaryContainer else cs.surfaceContainerHigh)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = if (accent) cs.onPrimaryContainer else cs.onSurface, maxLines = 1)
    }
}

/**
 * Sits above the keyboard: suggestions for what is being typed (from the Savah API, the keywords and the script's own names),
 * and the symbols that are slow to find on a phone keyboard.
 */
@Composable
fun ScriptKeyBar(state: ScriptEditorState, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val v = state.value
    val typed = remember(v.text, v.selection.end) { ScriptEditing.wordBefore(v.text, v.selection.end) }
    val suggestions = remember(v.text, v.selection.end) { if (v.selection.collapsed) ScriptEditing.suggestionsFor(v.text, v.selection.end) else emptyList() }
    Column(modifier.fillMaxWidth().background(cs.surfaceContainerLow)) {
        if (suggestions.isNotEmpty()) {
            LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(suggestions) { s ->
                    KeyChip(s.label, { state.complete(typed.length, s.insert, s.back) }, accent = true)
                }
            }
        }
        LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { KeyChip("Tab", { state.insert("  ") }) }
            items(listOf("(", ")", "{", "}", "[", "]", "\"", ";", ".", ",", "=", "!", "&&", "||", "=>", "+", "-", "<", ">")) { sym ->
                KeyChip(sym, { if (sym.length == 1) state.type(sym) else state.insert(sym) })
            }
            item { KeyChip("//", { state.toggleComment() }) }
        }
    }
}
