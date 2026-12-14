package lab12

import java.io.File
import java.io.IOException
import java.io.PrintStream
import kotlin.system.exitProcess

// Лабораторные работы №2 и №3. Вариант 12.
// Основной main ниже запускает демонстрацию, LexerTests.main — проверки.
// Граф хранится отдельно в automaton.dot и в работе программы не участвует.

/** Одинаковая кодировка в консоли IDE и при сохранении вывода в файл. */
fun configureConsole() {
    System.setOut(PrintStream(System.out, true, "UTF-8"))
    System.setErr(PrintStream(System.err, true, "UTF-8"))
}

/** Типы лексем и их коды в результирующей таблице. */
enum class Kind(val code: Int, val title: String) {
    ERROR(0, "ОШИБКА"),
    WHILE(1, "Ключевое слово while"),
    DO(2, "Ключевое слово do"),
    ID(3, "Идентификатор"),
    ROMAN(4, "Римское число"),
    COMPARE(5, "Оператор сравнения"),
    ARITHMETIC(6, "Арифметическая операция"),
    ASSIGN(7, "Присваивание"),
    SEPARATOR(8, "Разделитель")
}

/** Состояния посимвольного автомата; S — начало следующей лексемы. */
enum class State {
    S, ID, ROMAN, COLON, ASSIGN, COMPARE, ARITHMETIC, SEPARATOR,
    SLASH, COMMENT, STAR, ERROR
}

/** Лексема хранит полное написание и позицию начала в исходном файле. */
data class Token(
    val kind: Kind,
    val text: String,
    val line: Int,
    val column: Int,
    val message: String = ""
)

/**
 * Лексический анализатор варианта 12.
 * Распознаёт слова while/do, идентификаторы, римские числа и знаки операций.
 * Ошибка завершает только текущий фрагмент: затем анализ возвращается в S.
 */
class Lexer(input: String) {
    // CRLF и CR считаются одним переводом строки; BOM допустим только в начале.
    private val source = input.removePrefix("\uFEFF")
        .replace("\r\n", "\n").replace('\r', '\n')
    private var pos = 0
    private var line = 1
    private var column = 1
    private var state = State.S
    private var start = 0
    private var startLine = 1
    private var startColumn = 1
    private var errorMessage = ""
    private val tokens = mutableListOf<Token>()

    // null обозначает конец файла; настоящий символ NUL остаётся входным символом.
    private fun peek(): Char? = source.getOrNull(pos)
    private fun isLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
    private fun isWord(c: Char) = isLetter(c) || c in '0'..'9' || c == '_'
    private fun isRoman(c: Char) = c == 'X' || c == 'V' || c == 'I'
    private fun isSpace(c: Char) = c in " \t\n\u000B\u000C"

    // Символ границы остаётся во входе для следующего прохода через S.
    private fun isBoundary(c: Char?) =
        c == null || isSpace(c) || c in "+-<>=;:/"

    /** Читает один символ и обновляет позицию для диагностики. */
    private fun take(): Char {
        val c = source[pos++]
        if (c == '\n') {
            line++
            column = 1
        } else {
            column++
        }
        return c
    }

    /** Запоминает начало очередной лексемы или комментария. */
    private fun begin() {
        start = pos
        startLine = line
        startColumn = column
        errorMessage = ""
    }

    // Соответствует возврату по служебной метке # на графе.
    private fun emit(kind: Kind, message: String = "") {
        tokens += Token(kind, source.substring(start, pos), startLine, startColumn, message)
        state = State.S
    }

    // Ошибочный фрагмент дочитывается до границы, а не до конца всего файла.
    private fun fail(message: String) {
        errorMessage = message
        state = State.ERROR
    }

    /** Выполняет переходы автомата до конца входного текста. */
    fun scan(): List<Token> {
        while (pos < source.length || state != State.S) {
            val c = peek()
            when (state) {
                // Начало лексемы: сначала пропускаем пробельные символы.
                State.S -> {
                    if (c == null) break
                    if (isSpace(c)) {
                        take()
                        continue
                    }
                    begin()
                    take()
                    state = when {
                        isRoman(c) -> State.ROMAN
                        isLetter(c) || c == '_' -> State.ID
                        c == ':' -> State.COLON
                        c == '/' -> State.SLASH
                        c in "<=>" -> State.COMPARE
                        c in "+-" -> State.ARITHMETIC
                        c == ';' -> State.SEPARATOR
                        else -> State.ERROR
                    }
                    if (state == State.ERROR) {
                        errorMessage = if (c in '0'..'9') {
                            "Арабские числа не допускаются в варианте 12"
                        } else {
                            "Недопустимая лексема"
                        }
                    }
                }
                // Читаем слово целиком: while1 — идентификатор, а не while и 1.
                // Ветка ROMAN сохраняется только для последовательностей X, V, I.
                State.ID, State.ROMAN -> {
                    if (isBoundary(c)) {
                        val word = source.substring(start, pos)
                        val kind = when {
                            state == State.ROMAN -> Kind.ROMAN
                            word == "while" -> Kind.WHILE
                            word == "do" -> Kind.DO
                            else -> Kind.ID
                        }
                        emit(kind)
                    } else {
                        val next = take()
                        when {
                            !isWord(next) -> fail("Недопустимый символ внутри лексемы")
                            // Длина римской константы заданием не ограничена.
                            state == State.ROMAN && isRoman(next) -> Unit
                            pos - start > 32 -> fail("Длина идентификатора превышает 32 символа")
                            else -> state = State.ID
                        }
                    }
                }
                // Двоеточие допустимо только как первый символ присваивания.
                State.COLON -> {
                    if (c == '=') {
                        take()
                        state = State.ASSIGN
                    } else {
                        emit(Kind.ERROR, "После ':' ожидался символ '='")
                    }
                }
                State.ASSIGN -> emit(Kind.ASSIGN)
                State.COMPARE -> emit(Kind.COMPARE)
                State.ARITHMETIC -> emit(Kind.ARITHMETIC)
                State.SEPARATOR -> emit(Kind.SEPARATOR)
                // Деление не входит в вариант; слеш может открыть комментарий.
                State.SLASH -> {
                    if (c == '*') {
                        take()
                        state = State.COMMENT
                    } else {
                        emit(Kind.ERROR, "Символ '/' допустим только в начале комментария '/*'")
                    }
                }
                // В комментарии ищем первую звёздочку возможного закрытия.
                State.COMMENT -> {
                    if (c == null) {
                        fail("Незакрытый комментарий: ожидалось '*/'")
                    } else if (take() == '*') {
                        state = State.STAR
                    }
                }
                // Несколько звёздочек подряд допустимы; слеш закрывает комментарий.
                State.STAR -> {
                    when (c) {
                        null -> fail("Незакрытый комментарий: ожидалось '*/'")
                        '/' -> {
                            take()
                            state = State.S // Закрытый комментарий не попадает в таблицу.
                        }
                        '*' -> take()
                        else -> {
                            take()
                            state = State.COMMENT
                        }
                    }
                }
                // Граница не поглощается: её обработает следующее состояние S.
                State.ERROR -> {
                    if (isBoundary(c)) emit(Kind.ERROR, errorMessage) else take()
                }
            }
        }
        return tokens.toList()
    }
}

/** Делает управляющие символы видимыми в консольной таблице. */
fun escaped(text: String): String = buildString {
    for (c in text) append(when (c) {
        '\n' -> "\\n"
        '\t' -> "\\t"
        '\r' -> "\\r"
        '\\' -> "\\\\"
        else -> if (c.code < 32) "\\u%04x".format(c.code) else c.toString()
    })
}

// Сокращение влияет только на печать; полный текст остаётся в Token.
fun show(text: String): String {
    val escaped = escaped(text)
    return if (escaped.length <= 64) escaped else escaped.take(61) + "..."
}

/** Выводит лексемы, уникальные идентификаторы и отдельный список ошибок. */
fun printResult(tokens: List<Token>) {
    val identifiers = linkedMapOf<String, Int>()
    for (token in tokens) if (token.kind == Kind.ID) {
        identifiers.getOrPut(token.text) { identifiers.size + 1 }
    }
    val numberWidth = maxOf(1, tokens.size.toString().length)
    val textWidth = maxOf(7, tokens.maxOfOrNull { show(it.text).length } ?: 0)
    val typeWidth = maxOf(3, tokens.maxOfOrNull { it.kind.title.length } ?: 0)
    fun row(number: String, position: String, code: String, text: String, type: String, value: String) =
        listOf(number.padEnd(numberWidth), position.padEnd(14), code.padEnd(3),
            text.padEnd(textWidth), type.padEnd(typeWidth), value).joinToString(" | ")
    println("ТАБЛИЦА ЛЕКСЕМ")
    val header = row("№", "Строка:столбец", "Код", "Лексема", "Тип", "Значение")
    println(header)
    println("-".repeat(header.length))
    for ((index, token) in tokens.withIndex()) {
        val value = when (token.kind) {
            Kind.ID -> "id#${identifiers.getValue(token.text)}"
            Kind.ERROR -> "—"
            else -> show(token.text)
        }
        println(row((index + 1).toString(), "${token.line}:${token.column}",
            token.kind.code.toString(), show(token.text), token.kind.title, value))
    }
    println("\nТАБЛИЦА ИДЕНТИФИКАТОРОВ")
    println("Индекс | Имя")
    for ((name, index) in identifiers) println("${index.toString().padEnd(6)} | $name")
    val errors = tokens.filter { it.kind == Kind.ERROR }
    println("\nЛЕКСИЧЕСКИЕ ОШИБКИ")
    if (errors.isEmpty()) println("Нет")
    for (token in errors) {
        println("${token.line}:${token.column}: ${token.message} [${show(token.text)}]")
    }
    println("\nВсего лексем: ${tokens.size}; ошибок: ${errors.size}")
}

/**
 * Самостоятельная точка запуска проверок.
 * В IntelliJ IDEA нажмите Run рядом с main внутри этого объекта.
 * JUnit и другие библиотеки для проверок не требуются.
 */
object LexerTests {
    @JvmStatic
    fun main(args: Array<String>) {
        configureConsole()
        runAll()
    }

    fun runAll() {
        var passed = 0
        fun expect(name: String, source: String, vararg expected: Pair<Kind, String>) {
            val actual = Lexer(source).scan().map { it.kind to it.text }
            check(actual == expected.toList()) { "$name: ожидалось ${expected.toList()}, получено $actual" }
            passed++
            println("[OK] $name")
        }
        expect("Все классы", "while a<X do a:=a+I-V;",
            Kind.WHILE to "while", Kind.ID to "a", Kind.COMPARE to "<",
            Kind.ROMAN to "X", Kind.DO to "do", Kind.ID to "a", Kind.ASSIGN to ":=",
            Kind.ID to "a", Kind.ARITHMETIC to "+", Kind.ROMAN to "I",
            Kind.ARITHMETIC to "-", Kind.ROMAN to "V", Kind.SEPARATOR to ";")
        expect("Только целые слова", "while1 do_ While DO",
            Kind.ID to "while1", Kind.ID to "do_", Kind.ID to "While", Kind.ID to "DO")
        expect("Приоритет римских чисел", "IVX IIX XVIX Xray I1 IX_ ix L",
            Kind.ROMAN to "IVX", Kind.ROMAN to "IIX", Kind.ROMAN to "XVIX",
            Kind.ID to "Xray", Kind.ID to "I1", Kind.ID to "IX_", Kind.ID to "ix", Kind.ID to "L")
        expect("Арабские числа", "12 0 3.14 123abc;X",
            Kind.ERROR to "12", Kind.ERROR to "0", Kind.ERROR to "3.14",
            Kind.ERROR to "123abc", Kind.SEPARATOR to ";", Kind.ROMAN to "X")
        expect("Одиночное двоеточие", ":x : = :=",
            Kind.ERROR to ":", Kind.ID to "x", Kind.ERROR to ":",
            Kind.COMPARE to "=", Kind.ASSIGN to ":=")
        expect("Запрещённые лексемы", "* / ( ) \"x\" ? @",
            Kind.ERROR to "*", Kind.ERROR to "/", Kind.ERROR to "(", Kind.ERROR to ")",
            Kind.ERROR to "\"x\"", Kind.ERROR to "?", Kind.ERROR to "@")
        expect("Склейка с мусором", "bad@var;IX?+I",
            Kind.ERROR to "bad@var", Kind.SEPARATOR to ";", Kind.ERROR to "IX?",
            Kind.ARITHMETIC to "+", Kind.ROMAN to "I")
        expect("Комментарий разделяет лексемы", "a/* x */I/**/do",
            Kind.ID to "a", Kind.ROMAN to "I", Kind.DO to "do")
        expect("Звёздочки в комментарии", "/***/ /****/ /* a*b **c */X", Kind.ROMAN to "X")
        expect("Незакрытый комментарий", "/* abc", Kind.ERROR to "/* abc")
        expect("Незакрытый комментарий после звёздочки", "/* abc*", Kind.ERROR to "/* abc*")
        expect("Пропуск комментария без ограничения длины", "/*" + "a".repeat(100_000) + "*/X",
            Kind.ROMAN to "X")
        expect("Идентификатор длиной 32", "a".repeat(32), Kind.ID to "a".repeat(32))
        expect("Идентификатор длиной 33", "a".repeat(33) + ";I",
            Kind.ERROR to "a".repeat(33), Kind.SEPARATOR to ";", Kind.ROMAN to "I")
        expect("Длинное римское число", "X".repeat(80), Kind.ROMAN to "X".repeat(80))
        expect("Длинный римский префикс идентификатора", "X".repeat(32) + "a",
            Kind.ERROR to "X".repeat(32) + "a")
        expect("32 символа с римским префиксом", "X".repeat(31) + "a",
            Kind.ID to "X".repeat(31) + "a")
        expect("Конец файла в S", "")
        expect("Только пробелы", " \t\r\n\u000B\u000C")
        expect("Только комментарий", "/**/")
        expect("BOM", "\uFEFFwhile", Kind.WHILE to "while")
        expect("NUL не означает конец файла", "a\u0000b;I",
            Kind.ERROR to "a\u0000b", Kind.SEPARATOR to ";", Kind.ROMAN to "I")
        expect("Кириллица вне алфавита", "счётчик", Kind.ERROR to "счётчик")
        expect("Подчёркивание", "_ _a2", Kind.ID to "_", Kind.ID to "_a2")
        expect("Возврат после одиночного слеша", "/X", Kind.ERROR to "/", Kind.ROMAN to "X")
        expect("Ошибка перед комментарием", "123/*x*/a",
            Kind.ERROR to "123", Kind.ID to "a")
        expect("Сравнения односимвольные", "<>=", Kind.COMPARE to "<",
            Kind.COMPARE to ">", Kind.COMPARE to "=")
        val positions = Lexer("a\r\n/* x\r\ny */\r\ndo").scan()
        check(positions.map { it.line to it.column } == listOf(1 to 1, 4 to 1))
        passed++
        println("[OK] Позиции после CRLF и комментария")
        val unclosed = Lexer("a;\n  /* open").scan().last()
        check(unclosed.kind == Kind.ERROR && unclosed.line == 2 && unclosed.column == 3)
        passed++
        println("[OK] Позиция открытия незакрытого комментария")
        // Проверка завершения и восстановления после случайных ошибок.
        val random = kotlin.random.Random(12)
        val alphabet = "aIXV0_@;:+-<>=/*() \n\t"
        repeat(500) {
            val input = buildString { repeat(120) { append(alphabet[random.nextInt(alphabet.length)]) } }
            val tokens = Lexer(input).scan()
            check(tokens.all { it.text.isNotEmpty() && it.line > 0 && it.column > 0 })
            check(tokens.size <= input.length)
        }
        passed++
        println("[OK] 500 случайных входов: завершение и восстановление")
        println("Проверки пройдены: $passed (включая 500 случайных входов)")

    }
}

/**
 * Читает учебный пример из файла в рабочем каталоге.
 * При запуске проекта/собранного Gradle JAR пример также доступен как ресурс.
 */
fun readSample(name: String): String {
    val file = File(name)
    if (file.isFile) return file.readText(Charsets.UTF_8)
    val resource = Lexer::class.java.getResourceAsStream("/$name")
        ?: throw IOException("Не найден $name. Укажите папку проекта как Working directory.")
    return resource.bufferedReader(Charsets.UTF_8).use { it.readText() }
}

/** Показывает обычный анализ и восстановление после ожидаемых ошибок. */
fun runDemo() {
    for ((name, title) in listOf(
        "input.txt" to "1. Корректный пример",
        "errors.txt" to "2. Пример с ожидаемыми лексическими ошибками"
    )) {
        println("\n$title ($name)")
        println("=".repeat(72))
        val source = readSample(name)
        println("ИСХОДНЫЙ ТЕКСТ")
        println(source.trimEnd())
        println()
        printResult(Lexer(source).scan())
    }
    println("\nДемонстрация завершена. Проверки: запустите LexerTests.main.")
}

/**
 * Основная точка запуска. В IDE нажмите Run рядом с этой функцией.
 * Без аргументов выполняются оба демонстрационных сценария из файлов.
 * Можно передать путь к своему файлу или аргумент --self-test.
 */
fun main(args: Array<String>) {
    configureConsole()
    try {
        when {
            args.isEmpty() || args.contentEquals(arrayOf("--demo")) -> runDemo()
            args.contentEquals(arrayOf("--self-test")) -> LexerTests.runAll()
            args.size == 1 && !args[0].startsWith("--") -> {
                val source = File(args[0]).readText(Charsets.UTF_8)
                val tokens = Lexer(source).scan()
                printResult(tokens)
                if (tokens.any { it.kind == Kind.ERROR }) exitProcess(1)
            }
            else -> {
                System.err.println("Аргументы: <input.txt>, --demo или --self-test")
                exitProcess(2)
            }
        }
    } catch (error: IOException) {
        System.err.println("Ошибка чтения входного файла: ${error.message}")
        exitProcess(2)
    }
}
