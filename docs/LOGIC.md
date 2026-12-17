# Advanced logic (v0.0.5)

Everything here is pure Kotlin in `app/src/main/java/savah/assistant/logic/` and is unit-tested on a plain JVM
(`app/src/test/java/savah/assistant/logic/LogicTest.kt`). Flows that do not use any of it behave exactly as before.

## What was added

| Feature | Where you meet it |
|---|---|
| Nested **condition groups**: all / any / exactly one / at least N, each can be negated and hold other groups | Add a step → *Combine checks → A group of checks* |
| **Reusable logic blocks**: a named condition group or expression, used in many places | Flow settings → *Logic blocks* |
| **More comparisons**: does not equal, does not contain, starts with, ends with, at least, at most, between, one of, matches pattern, is empty, is not empty | Add a step → *Only if a variable…* |
| **Expressions**: `{count} > 3 and (status == "done" or contains({title}, "ok"))` | *Combine checks → An expression is true* |
| **Formulas** in *Set variable* (start the value with `=`) | `total` = `({price\|num} * {qty}) * 1.2` |
| **Transformations** on any `{placeholder}`: `{name\|trim\|upper}` | Value boxes offer the common ones as chips |
| **Try it** for expressions and groups, using each variable's starting value | The expression and group editors |

## Expressions

* Variables: `{name}` (with optional `|transforms`) or just `name`. Text in `"double"` or `'single'` quotes is taken **exactly as typed**,
  so `{braces}` inside quotes are not variables (this keeps regular expressions like `\d{3}` safe).
* Operators, tightest first: unary `-`, `* / %`, `+ -`, `== != < <= > >=`, `not`, `and`, `or`. The words `and or not` equal `&& || !`.
  A single `=` means `==`. Like Python, `not a == b` means `not (a == b)`.
* Comparing: two numbers compare as numbers; two dates (`"2026-12-31"`) or two times (`"07:30"`) compare by when they are; other text
  compares ignoring case. Ordering things that cannot be ordered (`<` on words) is **No**, never an error, as with the older conditions.
* `+` adds when both sides are numbers and joins text otherwise. **Quote dates**: unquoted `2026-12-31` is the sum 1983.
* Yes/no values accept `yes no true false on off 1 0`. A variable that is not set is empty; used where yes/no is needed, that is a problem.
* A problem while running (dividing by zero, a number that is not a number, an unusable pattern) makes the check **No**, and the run log gets a
  line such as *Check problem: Cannot divide by zero.* Notes describe the problem; they never contain a variable's value.

Functions: `if(test, a, b)`, `contains`, `startsWith`, `endsWith`, `matches(text, pattern)` (the whole text must fit), `isEmpty`,
`between(n, lo, hi)`, `oneOf(v, a, b…)`, `min`, `max`, `num`, `bool`, `str`, `hour()`, `minute()`, `dow()` (1 Monday … 7 Sunday), `day()`, `month()`,
`onScreen(label)`, `screenText(label)`, `appActive()`, and every transform as a function: `upper(x)`, `left(x, 3)`, `replace(x, "a", "b")`…

Limits: 400 characters, 300 tokens, 150 parts, 24 levels of nesting, and a work budget per check.

## Transformations

`{name|trim|upper}` changes the text put in place of the placeholder, never the variable. At most six per placeholder.
`trim upper lower title len reverse left:N right:N mid:S:N word:N before:T after:T replace:A:B remove:T count:T prefix:T suffix:T pad:N[:C]
default:T num digits int round[:N] floor ceil abs addDays:N addMinutes:N dayName`.
The last value of a transform may contain colons (`{s|after:Total:}`). A transform that cannot be applied (days added to something that is not a
date) leaves the placeholder as typed, like an unknown variable, and the flow checker warns about unreadable chains before a run.

## Condition groups

A group joins its items with **all of**, **any of**, **exactly one of** or **at least N of**, can be negated, and can hold other groups
(up to 6 deep, 40 parts). An **empty group is No**, never Yes, and is flagged as an error.
Evaluation short-circuits, so `any of [variable check, screen check]` can be settled by the variable alone.

## Reusable logic blocks

Blocks live **in the flow** (`Workflow.logic`), so backups, sharing, templates and copies carry them without any extra format.

* A **condition group** block takes no values and is used from a group ("Use saved group") or from an expression as `@name`.
* An **expression** block may take up to 4 values and is used as `@name(a, b)`. Inside the block its values hide variables of the same name.
* Names cannot change after creation (so nothing that uses them breaks). Blocks that use each other in a circle are refused (blocking error),
  and at run time a depth limit (8) and a step budget stop anything that slips through.
* Renaming a variable in the flow also renames it inside expressions, groups and blocks.

## Safety decisions (and why)

* **Screen not available counts the whole check as No**, even under `not`. Otherwise "not on screen" would turn into Yes just because the
  accessibility service was off. A check that is settled without the screen (`a or onScreen(…)` with `a` true) still answers.
* **Formulas are opt-in (`=`)**. Turning every `a-b-c` value into arithmetic would turn a date like `2026-12-31` into a number.
* **Regular expressions are bounded**: pattern length, input length and a fixed budget of character reads, so a pattern that would
  backtrack for ever answers "could not be used" instead of freezing the flow.
* **Taint is kept**: a formula that reads a variable read from the screen, a masked variable, or uses `screenText(...)` (directly or through a block)
  stores a value that is treated as read from the screen.
* **Nothing quotes values**: titles, notes, issues and log lines describe the check, not what it read.

## Format

* `Workflow.logic` is stored as `"logic": [{"n":name,"k":"C"|"E","b":body,"p":[values],"d":description}]`, only when non-empty.
* A group is stored as the condition's `value`, as compact JSON: `{"g":"ALL|ANY|ONE|MIN","m":N,"x":true,"i":[…]}`, a check is `{"c":{"t":…,"v":…}}`,
  a reference is `{"r":"name"}`.
* New condition types (`VAR_NOT_EQUALS … VAR_NOT_EMPTY`, `EXPR`, `LOGIC`) are appended to the enum. A flow that uses them opens in older
  builds as unreadable, so share them with people on 0.0.5 or later.
