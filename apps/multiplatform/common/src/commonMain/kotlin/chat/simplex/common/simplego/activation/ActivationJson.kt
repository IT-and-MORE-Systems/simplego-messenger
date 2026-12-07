package chat.simplex.common.simplego.activation

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*

/**
 * The payload's JSON reader. Section 12.1 requires that a duplicate key is refused and never read as
 * the last value; the kotlinx reader keeps the last value silently. So the text is first checked
 * against the strict JSON grammar of RFC 8259 with no duplicate key in any object, then read into a
 * tree. The top level must be an object.
 */
internal object StrictJson {
  fun parseObject(text: String): JsonObject {
    Checker(text).document()
    val element = try {
      Json.parseToJsonElement(text)
    } catch (e: SerializationException) {
      throw badPayload("the payload is not valid JSON")
    } catch (e: IllegalArgumentException) {
      throw badPayload("the payload is not valid JSON")
    }
    return element as? JsonObject ?: throw badPayload("the payload is not a JSON object")
  }

  private class Checker(private val s: String) {
    private var i = 0

    private fun fail(what: String): Nothing = throw badPayload("the payload is not valid JSON: $what at character $i")

    fun document() {
      ws()
      if (peek() != '{') fail("expected an object")
      value(0)
      ws()
      if (i != s.length) fail("trailing characters")
    }

    private fun peek(): Char? = if (i < s.length) s[i] else null

    private fun ws() {
      while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
    }

    private fun value(depth: Int) {
      if (depth > 32) fail("nested too deeply")
      ws()
      when (peek()) {
        '{' -> obj(depth)
        '[' -> arr(depth)
        '"' -> string()
        't' -> literal("true")
        'f' -> literal("false")
        'n' -> literal("null")
        else -> number()
      }
    }

    private fun obj(depth: Int) {
      i++
      val keys = HashSet<String>()
      ws()
      if (peek() == '}') {
        i++; return
      }
      while (true) {
        ws()
        if (peek() != '"') fail("expected a key")
        val key = string()
        if (!keys.add(key)) {
          val shown = if (key.length <= 32 && key.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }) " `$key`" else ""
          throw badPayload("duplicate field$shown: a duplicate key is refused, never read as the last value")
        }
        ws()
        if (peek() != ':') fail("expected :")
        i++
        value(depth + 1)
        ws()
        when (peek()) {
          ',' -> i++
          '}' -> {
            i++; return
          }
          else -> fail("expected , or }")
        }
      }
    }

    private fun arr(depth: Int) {
      i++
      ws()
      if (peek() == ']') {
        i++; return
      }
      while (true) {
        value(depth + 1)
        ws()
        when (peek()) {
          ',' -> i++
          ']' -> {
            i++; return
          }
          else -> fail("expected , or ]")
        }
      }
    }

    /** Returns the decoded string. */
    private fun string(): String {
      i++
      val out = StringBuilder()
      while (true) {
        val c = peek() ?: fail("unterminated string")
        i++
        when {
          c == '"' -> return out.toString()
          c == '\\' -> {
            val e = peek() ?: fail("unterminated escape")
            i++
            when (e) {
              '"', '\\', '/' -> out.append(e)
              'b' -> out.append('\b')
              'f' -> out.append('\u000c')
              'n' -> out.append('\n')
              'r' -> out.append('\r')
              't' -> out.append('\t')
              'u' -> {
                if (i + 4 > s.length) fail("short unicode escape")
                val h = s.substring(i, i + 4)
                if (!h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) fail("invalid unicode escape")
                out.append(h.toInt(16).toChar())
                i += 4
              }
              else -> fail("invalid escape")
            }
          }
          c < ' ' -> fail("control character in a string")
          else -> out.append(c)
        }
      }
    }

    private fun literal(word: String) {
      if (!s.startsWith(word, i)) fail("invalid literal")
      i += word.length
    }

    private fun digits(): Int {
      val start = i
      while (i < s.length && s[i] in '0'..'9') i++
      return i - start
    }

    private fun number() {
      if (peek() == '-') i++
      when (peek()) {
        '0' -> i++
        in '1'..'9' -> digits()
        else -> fail("unexpected character")
      }
      if (peek() == '.') {
        i++
        if (digits() == 0) fail("invalid number")
      }
      if (peek() == 'e' || peek() == 'E') {
        i++
        if (peek() == '+' || peek() == '-') i++
        if (digits() == 0) fail("invalid number")
      }
    }
  }
}

/** A string field, or a refusal naming it. */
internal fun JsonObject.requiredString(name: String, label: String = name): String {
  val p = this[name] as? JsonPrimitive
  if (p == null || !p.isString) throw badPayload("$label is missing or not a string")
  return p.content
}

/** A non-negative JSON integer: no string, no fraction, no exponent, no sign. */
internal fun JsonObject.requiredInteger(name: String, label: String = name): Long {
  val p = this[name] as? JsonPrimitive
  if (p == null || p.isString || p is JsonNull || p.content.isEmpty() || !p.content.all { it in '0'..'9' }) {
    throw badPayload("$label is missing or not a non-negative integer")
  }
  return p.content.toLongOrNull() ?: throw badPayload("$label is out of range")
}

/** Fail closed inside an object of section 12: a field that is not in [known] refuses the file. */
internal fun JsonObject.onlyFields(what: String, known: List<String>) {
  for (k in keys) {
    if (k !in known) {
      val shown = if (k.length <= 32 && k.all { it in 'a'..'z' || it in '0'..'9' || it == '_' }) " `$k`" else ""
      throw badPayload("$what: unknown field$shown, expected one of ${known.joinToString { "`$it`" }}")
    }
  }
}
