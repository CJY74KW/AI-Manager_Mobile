package com.smartnoti.assistant.analysis

import com.smartnoti.assistant.data.Category
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 외부 AI API 없이 한국어 키워드와 날짜 패턴(정규식)으로 알림을 분석한다.
 *  - 분류: 키워드 점수 (제출 / 일정 / 요청 / 일반)
 *  - 기한: 12월 1일, 12/1, 2026.12.1, 오늘·내일·모레, (이번 주/다음 주) 금요일 + 오후 3시, 18:00 ...
 *  - 제목: 날짜·시간 표현과 어미·조사를 제거한 핵심 문구
 * 날짜가 없거나 모호하면 기한을 비워 두고 검토 화면에서 사용자가 입력한다.
 */
object NotificationAnalyzer {

    data class Result(
        val category: Category,
        val title: String,
        val dueAt: Long?,
        val hasTime: Boolean
    )

    data class Due(val date: LocalDate, val time: LocalTime?)

    private val KEYWORDS: Map<Category, List<String>> = mapOf(
        Category.SUBMIT to listOf(
            "과제", "제출", "마감", "레포트", "리포트", "보고서", "업로드", "숙제", "퀴즈", "기한"
        ),
        Category.SCHEDULE to listOf(
            "회의", "모임", "미팅", "약속", "세미나", "스터디", "면담", "시험", "행사", "일정",
            "수업", "휴강", "보강", "만나", "만남", "회식", "발표회"
        ),
        Category.REQUEST to listOf(
            "검토", "부탁", "요청", "피드백", "회신", "답장", "확인해", "확인 바랍", "알려주",
            "공유해", "봐주", "봐 주"
        )
    )

    // ---- 날짜 패턴 ----
    private val P_FULL = Regex("(\\d{4})\\s*[년./-]\\s*(\\d{1,2})\\s*[월./-]\\s*(\\d{1,2})\\s*일?")
    private val P_MD_KR = Regex("(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일")
    private val P_MD_SLASH = Regex("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?![\\d/])")
    private val P_RELATIVE = Regex("(오늘|금일|내일|명일|모레|글피)")
    private val P_WEEKDAY = Regex("(이번\\s*주|금주|다음\\s*주|담주|차주)?\\s*([월화수목금토일])요일")
    private val P_WEEKDAY_PAREN = Regex("\\(\\s*[월화수목금토일]\\s*\\)")

    // ---- 시간 패턴 ----
    private const val MERIDIEM = "(오전|오후|저녁|밤|아침|새벽|낮)"
    private val P_TIME_WORD = Regex("(정오|자정)")
    private val P_TIME_COLON = Regex("$MERIDIEM?\\s*(\\d{1,2}):(\\d{2})")
    private val P_TIME_KR = Regex("$MERIDIEM?\\s*(\\d{1,2})\\s*시(?!간)(?:\\s*(\\d{1,2})\\s*분|\\s*(반))?")

    /** 제목 추출 시 제거할 패턴 (순서 중요) */
    private val REMOVE_PATTERNS = listOf(
        P_FULL, P_MD_KR, P_MD_SLASH, P_WEEKDAY_PAREN, P_WEEKDAY, P_RELATIVE,
        P_TIME_WORD, P_TIME_COLON, P_TIME_KR
    )
    private const val MARK = "§"
    private val P_MARK_RUN = Regex(
        "$MARK(?:[\\s~\\-]*$MARK)*(?:까지는|이전까지|전까지|까지|부터|에는|에|중으로|내로|안에|이내)?"
    )

    private val ENDINGS = listOf(
        "해 주시기 바랍니다", "해주시기 바랍니다", "하시기 바랍니다", "주시기 바랍니다",
        "부탁드립니다", "부탁드려요", "부탁합니다", "부탁해요", "부탁해", "바랍니다",
        "해 주세요", "해주세요", "하세요", "하십시오", "해야 합니다", "해야 해요",
        "가 예정되어 있습니다", "이 예정되어 있습니다", "가 있습니다", "이 있습니다",
        "가 있어요", "이 있어요", "가 있음", "이 있음", "있습니다", "있어요",
        "예정입니다", "입니다", "합니다", "됩니다", "해요", "할 것", "요망"
    ).sortedByDescending { it.length }

    fun analyze(title: String, body: String, receivedAt: Long, zone: ZoneId = ZoneId.systemDefault()): Result {
        val full = listOf(title, body).filter { it.isNotBlank() }.joinToString(" ")
        val category = classify(full)
        val base = Instant.ofEpochMilli(receivedAt).atZone(zone).toLocalDateTime()
        val mainText = body.ifBlank { title }
        val subText = if (body.isNotBlank()) title else ""
        // 날짜와 시간을 각각 본문 → 제목 순으로 찾는다.
        // (제목 "12월 3일 팀 회의" + 본문 "오후 2시 시작" 처럼 정보가 나뉘어 있는 경우)
        val due = combineDue(
            findDate(mainText, base.toLocalDate()) ?: findDate(subText, base.toLocalDate()),
            findTime(mainText) ?: findTime(subText),
            base
        )
        val dueAt = due?.let {
            it.date.atTime(it.time ?: LocalTime.of(23, 59)).atZone(zone).toInstant().toEpochMilli()
        }
        return Result(
            category = category,
            title = extractTitle(title, body),
            dueAt = dueAt,
            hasTime = due?.time != null
        )
    }

    // ------------------------------------------------------------------ 분류

    fun classify(text: String): Category {
        var best = Category.GENERAL
        var bestScore = 0
        // 동점이면 제출 > 일정 > 요청 순으로 우선
        for (cat in listOf(Category.SUBMIT, Category.SCHEDULE, Category.REQUEST)) {
            val score = KEYWORDS.getValue(cat).count { text.contains(it) }
            if (score > bestScore) {
                best = cat
                bestScore = score
            }
        }
        return best
    }

    // ------------------------------------------------------------------ 기한

    fun findDue(text: String, base: LocalDateTime): Due? =
        combineDue(findDate(text, base.toLocalDate()), findTime(text), base)

    private fun combineDue(date: LocalDate?, time: LocalTime?, base: LocalDateTime): Due? {
        if (date == null && time == null) return null
        if (date == null) {
            // 시간만 있으면 수신일 기준, 이미 지난 시간이면 다음 날
            var d = base.toLocalDate()
            if (time!!.isBefore(base.toLocalTime())) d = d.plusDays(1)
            return Due(d, time)
        }
        return Due(date, time)
    }

    fun findDate(text: String, today: LocalDate): LocalDate? {
        P_FULL.find(text)?.let { m ->
            safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                ?.let { return it }
        }
        P_MD_KR.find(text)?.let { m ->
            inferYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), today)?.let { return it }
        }
        P_MD_SLASH.find(text)?.let { m ->
            inferYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), today)?.let { return it }
        }
        P_RELATIVE.find(text)?.let { m ->
            val offset = when (m.groupValues[1]) {
                "오늘", "금일" -> 0L
                "내일", "명일" -> 1L
                "모레" -> 2L
                else -> 3L // 글피
            }
            return today.plusDays(offset)
        }
        P_WEEKDAY.find(text)?.let { m ->
            val target = when (m.groupValues[2]) {
                "월" -> DayOfWeek.MONDAY
                "화" -> DayOfWeek.TUESDAY
                "수" -> DayOfWeek.WEDNESDAY
                "목" -> DayOfWeek.THURSDAY
                "금" -> DayOfWeek.FRIDAY
                "토" -> DayOfWeek.SATURDAY
                else -> DayOfWeek.SUNDAY
            }
            val prefix = m.groupValues[1].replace(" ", "")
            val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
            return when (prefix) {
                "이번주", "금주" -> {
                    // 이미 지난 요일이면(예: 일요일에 "이번 주 금요일") 다가오는 요일로 본다
                    val d = monday.plusDays((target.value - 1).toLong())
                    if (d.isBefore(today)) d.plusDays(7) else d
                }
                "다음주", "담주", "차주" -> monday.plusDays(7L + target.value - 1)
                else -> {
                    var d = today
                    while (d.dayOfWeek != target) d = d.plusDays(1)
                    d
                }
            }
        }
        return null
    }

    fun findTime(text: String): LocalTime? {
        P_TIME_WORD.find(text)?.let { m ->
            return if (m.groupValues[1] == "정오") LocalTime.NOON else LocalTime.of(23, 59)
        }
        P_TIME_COLON.find(text)?.let { m ->
            toTime(m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.groupValues[1])?.let { return it }
        }
        P_TIME_KR.find(text)?.let { m ->
            val minute = when {
                m.groupValues[3].isNotEmpty() -> m.groupValues[3].toInt()
                m.groupValues[4].isNotEmpty() -> 30
                else -> 0
            }
            toTime(m.groupValues[2].toInt(), minute, m.groupValues[1])?.let { return it }
        }
        return null
    }

    private fun toTime(hourIn: Int, minute: Int, meridiem: String): LocalTime? {
        var hour = hourIn
        when (meridiem) {
            "오후", "저녁", "밤" -> if (hour < 12) hour += 12
            "낮" -> if (hour in 1..6) hour += 12
            "오전", "아침", "새벽" -> if (hour == 12) hour = 0
            else -> if (hour in 1..7) hour += 12 // "3시 회의" → 보통 오후로 해석
        }
        if (hour == 24 && minute == 0) return LocalTime.of(23, 59)
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? =
        try {
            LocalDate.of(y, m, d)
        } catch (e: DateTimeException) {
            null
        }

    /** 연도가 없는 날짜: 수신일 기준 60일 이상 지난 날짜면 내년으로 본다 (예: 12/30 수신, 1/3 마감) */
    private fun inferYear(m: Int, d: Int, today: LocalDate): LocalDate? {
        val candidate = safeDate(today.year, m, d) ?: return null
        return if (candidate.isBefore(today.minusDays(60))) candidate.plusYears(1) else candidate
    }

    // ------------------------------------------------------------------ 제목

    fun extractTitle(notiTitle: String, body: String): String {
        val source = body.ifBlank { notiTitle }
        val sentences = source.split(Regex("(?<=[.!?。])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        // 1) 할 일 키워드가 있는 본문 문장
        // 2) 본문에 키워드가 없고 알림 제목에 날짜·시간이 있으면 제목 (예: "12월 3일 팀 회의" / "오후 2시 시작합니다")
        // 3) 날짜 표현이 있는 문장 → 첫 문장
        val sentence = sentences.firstOrNull { hasKeyword(it) }
            ?: notiTitle.takeIf { body.isNotBlank() && hasDateOrTime(it) }
            ?: sentences.firstOrNull { hasSignal(it) }
            ?: sentences.firstOrNull()
            ?: ""

        var s = sentence.replace("[", " ").replace("]", " ")
        for (p in REMOVE_PATTERNS) s = p.replace(s, MARK)
        s = P_MARK_RUN.replace(s, " ")
        s = s.replace(MARK, " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        s = s.replace(Regex("[.!?~。]+$"), "").trim()

        // 끝의 어미 제거 (최대 2회: "제출해 주시기 바랍니다" 등)
        repeat(2) {
            val ending = ENDINGS.firstOrNull { s.endsWith(it) }
            if (ending != null) s = s.dropLast(ending.length).trim()
        }
        // 목적격 조사 제거: "과제를 제출" → "과제 제출"
        s = s.replace(Regex("([가-힣])(을|를)(?=\\s|$)"), "$1")
        s = s.replace(Regex("^[,·:\\-\\s]+|[,·:\\-\\s]+$"), "")
        s = s.replace(Regex("\\s+"), " ").trim()

        if (s.length < 2) s = notiTitle.trim().ifBlank { "새 할 일" }
        return if (s.length > 40) s.take(40) + "…" else s
    }

    private fun hasKeyword(sentence: String): Boolean =
        KEYWORDS.values.any { list -> list.any { sentence.contains(it) } }

    private fun hasSignal(sentence: String): Boolean =
        hasKeyword(sentence) ||
            P_MD_KR.containsMatchIn(sentence) || P_RELATIVE.containsMatchIn(sentence) ||
            P_MD_SLASH.containsMatchIn(sentence)

    private fun hasDateOrTime(text: String): Boolean =
        listOf(P_FULL, P_MD_KR, P_MD_SLASH, P_RELATIVE, P_WEEKDAY, P_TIME_WORD, P_TIME_COLON, P_TIME_KR)
            .any { it.containsMatchIn(text) }
}
