import java.io.File
import kotlin.system.exitProcess

System.setOut(java.io.PrintStream(System.out, true, Charsets.UTF_8.name()))
System.setErr(java.io.PrintStream(System.err, true, Charsets.UTF_8.name()))

enum class Kind(val title: String) {
    WHILE("ключевое слово"), DO("ключевое слово"), ID("идентификатор"), ROMAN("римское число"),
    SYMBOL("знак"), ERROR("ошибка")
}
data class Token(val text: String, val kind: Kind, val line: Int, val column: Int, val problem: String = "") {
    fun terminal() = if (kind == Kind.ID || kind == Kind.ROMAN) "a" else text
}

// Сканер из работ 2–3: допустимы латинские имена и комментарии /* ... */.
class Lexer(private val source: String) {
    private var pos = 0
    private var line = 1
    private var col = 1
    private fun peek(offset: Int = 0) = source.getOrNull(pos + offset)
    private fun take(): Char {
        val c = source[pos++]
        if (c == '\n') { line++; col = 1 } else col++
        return c
    }
    private fun letter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
    private fun digit(c: Char) = c in '0'..'9'
    private fun word(c: Char) = letter(c) || digit(c) || c == '_'
    private fun boundary(c: Char?) = c == null || c.isWhitespace() || c in ";<>=+-:" || (c == '/' && peek(1) == '*')
    fun scan(): List<Token> {
        val tokens = mutableListOf<Token>()
        while (pos < source.length) {
            if (peek()!!.isWhitespace()) { take(); continue }
            val start = pos; val l = line; val c = col
            fun add(kind: Kind, message: String = "") { tokens += Token(source.substring(start, pos), kind, l, c, message) }
            if (peek() == '/' && peek(1) == '*') {
                take(); take()
                while (peek() != null && !(peek() == '*' && peek(1) == '/')) take()
                if (peek() == null) add(Kind.ERROR, "незакрытый комментарий") else { take(); take() }
                continue
            }
            val ch = peek()!!
            if (word(ch)) {
                while (peek()?.let(::word) == true) take()
                if (!boundary(peek())) {
                    while (!boundary(peek())) take()
                    add(Kind.ERROR, "недопустимая лексема")
                    continue
                }
                val w = source.substring(start, pos)
                when {
                    digit(ch) -> add(Kind.ERROR, "арабские числа и слова с цифры недопустимы")
                    w == "while" -> add(Kind.WHILE)
                    w == "do" -> add(Kind.DO)
                    w.all { it in "XVI" } -> add(Kind.ROMAN)
                    w.length > 32 -> add(Kind.ERROR, "идентификатор длиннее 32 символов")
                    else -> add(Kind.ID)
                }
            } else when (ch) {
                ':' -> { take(); if (peek() == '=') { take(); add(Kind.SYMBOL) } else add(Kind.ERROR, "после : ожидался =") }
                in ";<>=+-" -> { take(); add(Kind.SYMBOL) }
                else -> { take(); add(Kind.ERROR, "недопустимый символ") }
            }
        }
        return tokens
    }
}

data class Rule(val left: String, val right: List<String>) {
    override fun toString() = "$left → ${right.joinToString(" ")}"
}
val rules = listOf(
    Rule("S", listOf("F", ";")),
    Rule("F", listOf("while", "T", "do", "a", ":=", "E")),
    Rule("F", listOf("a", ":=", "E")),
    Rule("T", listOf("E", "<", "E")),
    Rule("T", listOf("E", ">", "E")),
    Rule("T", listOf("E", "=", "E")),
    Rule("E", listOf("E", "+", "a")),
    Rule("E", listOf("E", "-", "a")),
    Rule("E", listOf("a"))
)
val nonterminals = listOf("S", "F", "T", "E")
val terminals = listOf("while", "do", "a", ":=", "<", ">", "=", "+", "-", ";")
fun nt(s: String) = s in nonterminals

// Крайние символы L/R и терминальные множества Lt/Rt (FIRSTVT/LASTVT).
fun edges(left: Boolean, terminalOnly: Boolean): Pair<Map<String, Set<String>>, Map<String, Set<String>>> {
    val sets = nonterminals.associateWith { linkedSetOf<String>() }
    for (rule in rules) {
        val seq = if (left) rule.right else rule.right.reversed()
        if (!terminalOnly) sets.getValue(rule.left).add(seq.first())
        else {
            if (!nt(seq.first())) sets.getValue(rule.left).add(seq.first())
            if (seq.size > 1 && nt(seq.first()) && !nt(seq[1])) sets.getValue(rule.left).add(seq[1])
        }
    }
    val initial = sets.mapValues { it.value.toSet() }
    var changed: Boolean
    do {
        changed = false
        for (rule in rules) {
            val edge = if (left) rule.right.first() else rule.right.last()
            if (nt(edge)) changed = sets.getValue(rule.left).addAll(sets.getValue(edge).toList()) || changed
        }
    } while (changed)
    return initial to sets.mapValues { it.value.toSet() }
}
val l = edges(true, false); val r = edges(false, false)
val lt = edges(true, true); val rt = edges(false, true)
val matrix = mutableMapOf<Pair<String, String>, Char>()
fun relation(a: String, b: String, value: Char) {
    val previous = matrix.putIfAbsent(a to b, value)
    check(previous == null || previous == value) { "Конфликт отношений: $a $previous/$value $b" }
}
for (rule in rules) {
    val p = rule.right
    for (i in 0 until p.lastIndex) {
        val x = p[i]; val y = p[i + 1]
        if (!nt(x) && !nt(y)) relation(x, y, '=')
        if (!nt(x) && nt(y)) for (b in lt.second.getValue(y)) relation(x, b, '<')
        if (nt(x) && !nt(y)) for (a in rt.second.getValue(x)) relation(a, y, '>')
        if (i + 2 < p.size && !nt(x) && nt(y) && !nt(p[i + 2])) relation(x, p[i + 2], '=')
    }
}
for (a in lt.second.getValue("S")) relation("⊥н", a, '<')
for (a in rt.second.getValue("S")) relation(a, "⊥к", '>')

fun showSets(label: String, values: Map<String, Set<String>>) {
    println("$label: " + nonterminals.joinToString("; ") { "$it={${values.getValue(it).sorted().joinToString(", ")}}" })
}
fun printGrammar() {
    println("ПРАВИЛА ГРАММАТИКИ:")
    rules.forEachIndexed { i, rule -> println("${i + 1}. $rule") }
    showSets("L, шаг 1", l.first); showSets("L, замыкание", l.second)
    showSets("R, шаг 1", r.first); showSets("R, замыкание", r.second)
    showSets("Lt", lt.second); showSets("Rt", rt.second)
    val columns = terminals + "⊥к"
    println("\nМАТРИЦА: строка — левый терминал, столбец — правый; . — отношения нет")
    println((listOf("") + columns).joinToString("\t"))
    for (row in listOf("⊥н") + terminals) println((listOf(row) + columns.map { matrix[row to it]?.toString() ?: "." }).joinToString("\t"))
}

data class Node(val symbol: String, val children: List<Node> = emptyList(), val token: Token? = null)
data class StackItem(val symbol: String, val node: Node? = null)
data class ParseResult(val root: Node?, val reductions: List<Int>, val error: String?)
fun parse(tokens: List<Token>): ParseResult {
    val input = tokens.map { it.terminal() } + "⊥к"
    val stack = mutableListOf(StackItem("⊥н"))
    val reductions = mutableListOf<Int>()
    var pos = 0
    var step = 1
    println("\nРАЗБОР: шаг | стек | оставшийся ввод | действие")
    fun trace(action: String) {
        println("${step++} | ${stack.joinToString(" ") { it.symbol }} | ${input.drop(pos).joinToString(" ")} | $action")
    }
    fun fail(message: String): ParseResult { trace("ОШИБКА: $message"); return ParseResult(null, reductions, message) }
    while (true) {
        if (pos == tokens.size && stack.map { it.symbol } == listOf("⊥н", "S")) {
            trace("цепочка принята")
            return ParseResult(stack.last().node, reductions, null)
        }
        val top = stack.indexOfLast { !nt(it.symbol) }
        val current = input[pos]
        val rel = matrix[stack[top].symbol to current]
            ?: return fail("нет отношения между '${stack[top].symbol}' и '$current'")
        if (rel == '<' || rel == '=') {
            if (pos >= tokens.size) return fail("неожиданный конец ввода")
            trace("сдвиг $current ($rel)")
            stack += StackItem(current, Node(current, token = tokens[pos]))
            pos++
        } else {
            // Найти левую границу основы по отношениям между соседними терминалами.
            var firstTerminal = top
            while (true) {
                val previous = (firstTerminal - 1 downTo 0).firstOrNull { !nt(stack[it].symbol) }
                    ?: return fail("не найдена левая граница основы")
                val edge = matrix[stack[previous].symbol to stack[firstTerminal].symbol]
                    ?: return fail("нет отношения при поиске основы")
                if (edge == '<') break
                if (edge != '=') return fail("некорректная граница основы")
                firstTerminal = previous
            }
            val previous = (firstTerminal - 1 downTo 0).first { !nt(stack[it].symbol) }
            val start = previous + 1
            val handle = stack.drop(start).map { it.symbol }
            val ruleIndex = rules.indexOfFirst { it.right == handle }
            if (ruleIndex < 0) return fail("нет правила для основы '${handle.joinToString(" ")}'")
            val rule = rules[ruleIndex]
            trace("свёртка ${ruleIndex + 1}: $rule")
            val children = stack.drop(start).map { it.node!! }
            while (stack.size > start) stack.removeAt(stack.lastIndex)
            stack += StackItem(rule.left, Node(rule.left, children))
            reductions += ruleIndex + 1
        }
    }
}
fun tree(node: Node, prefix: String = "", last: Boolean = true, root: Boolean = true) {
    val suffix = if (node.token != null && node.symbol == "a") " [${node.token.text}]" else ""
    println(prefix + (if (root) "" else if (last) "└── " else "├── ") + node.symbol + suffix)
    val next = prefix + if (root) "" else if (last) "    " else "│   "
    node.children.forEachIndexed { i, child -> tree(child, next, i == node.children.lastIndex, false) }
}
fun derivation(reductions: List<Int>) {
    val form = mutableListOf("S")
    println("\nПРАВОСТОРОННИЙ ВЫВОД:")
    println(form.joinToString(" "))
    for (number in reductions.asReversed()) {
        val rule = rules[number - 1]
        val i = form.indexOfLast { nt(it) }
        check(i >= 0 && form[i] == rule.left) { "Невозможно восстановить вывод по правилу $number" }
        form.removeAt(i); form.addAll(i, rule.right)
        println("⇒ ${form.joinToString(" ")}  (правило $number)")
    }
}
fun visible(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")

if (args.size == 1 && args[0] == "--grammar") { printGrammar(); exitProcess(0) }
if (args.size != 1) { System.err.println("Использование: kotlinc -script lab45_variant12.kts -- <файл> | --grammar"); exitProcess(2) }
val source = try { File(args[0]).readText(Charsets.UTF_8).removePrefix("\uFEFF") }
catch (e: Exception) { System.err.println("Ошибка чтения: ${e.message}"); exitProcess(2) }
val tokens = Lexer(source).scan()
println("ТАБЛИЦА ЛЕКСЕМ: № | позиция | лексема | тип | терминал / ошибка")
tokens.forEachIndexed { i, t -> println("${i + 1} | ${t.line}:${t.column} | ${visible(t.text)} | ${t.kind.title} | ${if (t.kind == Kind.ERROR) t.problem else t.terminal()}") }
if (tokens.any { it.kind == Kind.ERROR }) { println("Лексическая ошибка: синтаксический разбор не выполнялся."); exitProcess(1) }
println("\nТЕРМИНАЛЬНАЯ ЦЕПОЧКА: ${tokens.joinToString(" ") { it.terminal() }}")
val result = parse(tokens)
if (result.error != null) { println("Синтаксическая ошибка: ${result.error}"); exitProcess(1) }
println("\nПОРЯДОК СВЁРТОК: ${result.reductions.joinToString(", ")}")
derivation(result.reductions)
println("\nДЕРЕВО ВЫВОДА (a [значение лексемы]):")
tree(result.root!!)
