package com.blazify.video.core.browse

/**
 * Chapters written out by hand, as people do in a description or a comment: lines that
 * start or end with a time, such as "12:30 The second act" or "Q&A - 1:02:15". Null unless
 * the text lists at least three distinct times, in order and inside the video's [lengthMs],
 * each with a name, so a stray time in a sentence is never taken for a list.
 */
fun chaptersIn(text: String, lengthMs: Long): List<Chapter>? {
    val found = text.lines().mapNotNull { line -> chapterOn(line.trim()) }
    if (found.size < MIN_CHAPTERS) return null
    val times = found.map { it.startMs }
    if (times.zipWithNext().any { (a, b) -> b <= a }) return null
    if (lengthMs > 0 && times.last() >= lengthMs) return null
    return found
}

/** The chapter named on one line: a time at its start or its end, and the words around it. */
private fun chapterOn(line: String): Chapter? {
    val at = (LEADING.find(line) ?: TRAILING.find(line)) ?: return null
    val title = line.removeRange(at.range).trim().trim(*SEPARATORS).trim()
    if (title.length < 2) return null
    return Chapter(title, millisOf(at.groupValues[1]) ?: return null, null)
}

/** "1:02:15" as 3735000 ms, "12:30" as 750000 ms. */
private fun millisOf(time: String): Long? {
    val parts = time.split(':').map { it.toLongOrNull() ?: return null }
    if (parts.drop(1).any { it >= 60 }) return null
    return parts.fold(0L) { total, part -> total * 60 + part } * 1000
}

private const val MIN_CHAPTERS = 3
private val LEADING = Regex("""^[(\[]?((?:\d{1,2}:)?\d{1,2}:\d{2})[)\]]?(?=\s|$|[-–—:|.)])""")
private val TRAILING = Regex("""(?<=\s)[(\[]?((?:\d{1,2}:)?\d{1,2}:\d{2})[)\]]?$""")
private val SEPARATORS = charArrayOf('-', '–', '—', ':', '|', '.', '•', '·', ')', ']')
