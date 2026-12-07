package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*

// The optional `features` and `directory` objects of the payload (section 12 with the amendments of
// 12.4). Optional in the payload, fail closed inside: an unknown name, value or field, a `null`, a
// wrong type or a missing required field refuses the whole file (bad_payload, step 5).

enum class FeatureValue(val json: String) {
  ON("on"),
  OFF("off"),
  ASK("ask");

  companion object {
    fun fromJson(s: String): FeatureValue? = entries.firstOrNull { it.json == s }
  }
}

/**
 * The feature profile (section 12.1). [switches] holds the switches present in the file, sorted by
 * name; a missing switch is not fixed, like `ask`.
 */
class Features internal constructor(val profileVersion: Int, val switches: Map<String, FeatureValue>) {
  operator fun get(name: String): FeatureValue? = switches[name]

  /** The keys sorted, no spaces, UTF-8, nothing normalized; `profile_version` written as `1`. */
  fun canonicalJson(): String =
    (switches.mapValues { "\"${it.value.json}\"" } + ("profile_version" to profileVersion.toString()))
      .toSortedMap()
      .entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" }

  /** `features_profile`: the first 16 lowercase hex characters of SHA-256 over [canonicalJson]. */
  val profile: String get() = sha256(canonicalJson().toByteArray(Charsets.UTF_8)).toHex().take(16)

  /** `features_fixed`: the switches with `on` or `off`, sorted by name, as `name:value` joined by `,`. */
  val fixed: String get() = switches.filterValues { it != FeatureValue.ASK }.entries.joinToString(",") { "${it.key}:${it.value.json}" }

  /**
   * How this profile changes [before] (section 12.1: shown before an update is applied; a switch
   * that goes from `off` to `on` or `ask` is named explicitly). One line per changed switch, the
   * lines that unfix an `off` first.
   */
  fun changesFrom(before: Features?): List<String> {
    fun show(v: FeatureValue?) = v?.json ?: "missing"
    val unfixed = ArrayList<String>()
    val other = ArrayList<String>()
    for (n in SWITCHES.sorted()) {
      val a = before?.get(n)
      val b = get(n)
      if (a == b) continue
      val line = "$n: ${show(a)} -> ${show(b)}"
      if (a == FeatureValue.OFF) unfixed += "$line (NO LONGER FIXED OFF)" else other += line
    }
    return unfixed + other
  }

  override fun equals(other: Any?): Boolean = other is Features && other.profileVersion == profileVersion && other.switches == switches
  override fun hashCode(): Int = switches.hashCode()
  override fun toString(): String = "Features(profile $profile, fixed $fixed)"

  companion object {
    const val PROFILE_VERSION = 1

    /** The switch names of the section 12.1 table. */
    val SWITCHES = listOf(
      "groups", "channels", "preset_servers", "calls", "files", "voice_messages", "calculator_disguise",
      "laptop_link", "developer_tools", "vault",
    )

    /** Switches that exist only on the desktop. */
    val DESKTOP_ONLY = setOf("developer_tools", "laptop_link", "vault")

    /** Step 5: structure, names, values and `profile_version`. */
    internal fun parse(element: JsonElement): Features {
      val obj = element as? JsonObject ?: throw badPayload("features must be a JSON object")
      obj.onlyFields("features", listOf("profile_version") + SWITCHES)
      if (!obj.containsKey("profile_version")) throw badPayload("features: missing field `profile_version`")
      val version = obj.requiredInteger("profile_version", "features: profile_version")
      val switches = sortedMapOf<String, FeatureValue>()
      for (name in SWITCHES) {
        val v = obj[name] ?: continue
        val p = v as? JsonPrimitive
        if (p == null || !p.isString) throw badPayload("features: $name must be on, off or ask")
        switches[name] = FeatureValue.fromJson(p.content) ?: throw badPayload("features: $name must be on, off or ask")
      }
      if (version != PROFILE_VERSION.toLong()) throw badPayload("features: profile_version must be 1")
      return Features(PROFILE_VERSION, switches)
    }
  }

  /** Step 6, after the device class: a switch of the other device class may be `off` or `ask`, never `on`. */
  internal fun checkClass(deviceClass: DeviceClass) {
    if (deviceClass != DeviceClass.PHONE) return
    for ((name, v) in switches) {
      if (v == FeatureValue.ON && name in DESKTOP_ONLY) {
        throw badPayload("features: $name exists only on the desktop; a phone file may set it off or ask, not on")
      }
    }
  }
}

enum class DirectoryRole(val json: String) {
  OWNER("owner"),
  MEMBER("member");

  companion object {
    fun fromJson(s: String): DirectoryRole? = entries.firstOrNull { it.json == s }
  }
}

/** A group of the directory. The link lets anyone join while the organizer is online; [toString] hides it. */
class DirectoryGroup internal constructor(val name: String, val link: String, val directContacts: Boolean) {
  override fun toString(): String = "DirectoryGroup(<hidden>, direct contacts $directContacts)"
}

/**
 * The customer directory (section 12.2), only in activation files. [displayName] is personal data;
 * [toString] shows neither it nor the group names or links.
 */
class Directory internal constructor(
  val directoryVersion: Int,
  val setId: String,
  val displayName: String,
  val role: DirectoryRole,
  val groups: List<DirectoryGroup>,
) {
  override fun toString(): String = "Directory(set ${setId.take(4)}..., ${role.json}, ${groups.size} groups)"

  companion object {
    const val DIRECTORY_VERSION = 1
    const val MAX_NAME_CHARS = 50
    const val MAX_GROUPS = 20
    private val FIELDS = listOf("directory_version", "set_id", "display_name", "role", "groups")
    private val GROUP_FIELDS = listOf("name", "link", "direct_contacts")

    /** Step 5: structure and every field rule except the group links, which are checked with the addresses. */
    internal fun parse(element: JsonElement): Directory {
      val obj = element as? JsonObject ?: throw badPayload("directory must be a JSON object")
      obj.onlyFields("directory", FIELDS)
      for (f in FIELDS) if (!obj.containsKey(f)) throw badPayload("directory: missing field `$f`")
      val version = obj.requiredInteger("directory_version", "directory: directory_version")
      val setId = obj.requiredString("set_id", "directory: set_id")
      val displayName = obj.requiredString("display_name", "directory: display_name")
      val role = DirectoryRole.fromJson(obj.requiredString("role", "directory: role"))
        ?: throw badPayload("directory: role must be owner or member")
      val groupsJson = obj["groups"] as? JsonArray ?: throw badPayload("directory: groups must be a list of objects")
      val groups = groupsJson.mapIndexed { i, e ->
        val label = "directory.groups[$i]"
        val g = e as? JsonObject ?: throw badPayload("$label must be a JSON object")
        g.onlyFields(label, GROUP_FIELDS)
        for (f in GROUP_FIELDS) if (!g.containsKey(f)) throw badPayload("$label: missing field `$f`")
        val dc = g["direct_contacts"] as? JsonPrimitive
        if (dc == null || dc.isString || dc.booleanOrNull == null) throw badPayload("$label.direct_contacts must be true or false")
        DirectoryGroup(g.requiredString("name", "$label.name"), g.requiredString("link", "$label.link"), dc.boolean)
      }
      if (version != DIRECTORY_VERSION.toLong()) throw badPayload("directory: directory_version must be 1")
      if (lowerHexToBytes(setId, 16) == null) throw badPayload("directory: set_id must be 32 lowercase hex characters")
      checkName("directory: display_name", displayName)
      if (groups.isEmpty() || groups.size > MAX_GROUPS) {
        throw badPayload("directory: groups must have 1 to $MAX_GROUPS entries, it has ${groups.size}")
      }
      groups.forEachIndexed { i, g -> checkName("directory.groups[$i].name", g.name) }
      return Directory(DIRECTORY_VERSION, setId, displayName, role, groups)
    }

    /**
     * Latin letters: `A-Z a-z`, and the letters of Latin-1 Supplement, Latin Extended-A and -B and
     * Latin Extended Additional (U+00C0 to U+024F without U+00D7 and U+00F7, U+1E00 to U+1EFF).
     */
    private fun isLatinLetter(c: Int): Boolean =
      c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || (c in 0xC0..0x24F && c != 0xD7 && c != 0xF7) || c in 0x1E00..0x1EFF

    private fun isAccepted(c: Int): Boolean = isLatinLetter(c) || c in '0'.code..'9'.code || c == ' '.code || c == '-'.code

    private const val PROHIBITED = ".,;/\\#@'\"`~"

    /**
     * The v7.1.4 core's `mkValidName`, exact for the accepted characters (letters and digits are a
     * valid first character, `-` is dash punctuation).
     */
    internal fun mkValidName(s: String): String {
      val out = ArrayList<Int>()
      var prev = 0
      var punct = 0
      for (c0 in s.codePoints().toArray()) {
        val c = if (Character.isWhitespace(c0) || Character.isSpaceChar(c0)) ' '.code else c0
        val isPunct = c == '-'.code
        val first = isLatinLetter(c) || c in '0'.code..'9'.code
        val valid = when {
          c < 0x10000 && PROHIBITED.indexOf(c.toChar()) >= 0 -> false
          prev == 0 -> c > ' '.code && first
          prev == ' '.code -> first || (punct == 0 && isPunct)
          punct > 0 -> first || c == ' '.code
          else -> first || c == ' '.code || isPunct
        }
        if (valid) {
          out += c
          prev = c
          punct = if (isPunct) punct + 1 else if (c == ' '.code) punct else 0
        }
      }
      val taken = out.take(MAX_NAME_CHARS).toMutableList()
      while (taken.isNotEmpty() && taken.last() == ' '.code) taken.removeAt(taken.size - 1)
      return String(taken.toIntArray(), 0, taken.size)
    }

    /** A name of 12.4. A refusal never repeats the name (personal data); a refused character is named by its code point. */
    internal fun checkName(what: String, s: String) {
      val cps = s.codePoints().toArray()
      if (cps.isEmpty() || cps.size > MAX_NAME_CHARS) throw badPayload("$what must have 1 to $MAX_NAME_CHARS characters, it has ${cps.size}")
      cps.firstOrNull { !isAccepted(it) }?.let { c ->
        val shown = if (Character.isISOControl(c) || Character.isWhitespace(c)) "" else "\"${String(intArrayOf(c), 0, 1)}\" "
        throw badPayload(
          "$what: the character $shown(U+${"%04X".format(c)}) is not accepted; a name may hold Latin letters (also accented letters " +
            "and umlauts, each as one character), digits, spaces and hyphens"
        )
      }
      if (mkValidName(s) != s) {
        throw badPayload(
          "$what is not a valid SimpleX name: it must start with a letter or digit, must not end with a space, and must not have " +
            "two spaces or two hyphens in a row (also not with a space between the hyphens)"
        )
      }
    }
  }
}
