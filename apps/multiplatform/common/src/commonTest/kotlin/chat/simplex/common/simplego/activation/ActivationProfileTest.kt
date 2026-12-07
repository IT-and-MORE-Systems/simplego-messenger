package chat.simplex.common.simplego.activation

import kotlinx.serialization.json.*
import kotlin.test.*

/** Section 12: the feature profile and the directory names, beside the vectors. */
class ActivationProfileTest {
  private fun features(vararg switches: Pair<String, String>, version: JsonElement = JsonPrimitive(1)) =
    Features.parse(buildJsonObject {
      put("profile_version", version)
      switches.forEach { (k, v) -> put(k, v) }
    })

  @Test
  fun theProfileOfTheExampleInSection12() {
    val f = features(
      "groups" to "off", "channels" to "off", "preset_servers" to "off", "calls" to "on",
      "files" to "on", "voice_messages" to "on", "calculator_disguise" to "on",
    )
    assertEquals("82c3232f78958958", f.profile)
    assertEquals("calculator_disguise:on,calls:on,channels:off,files:on,groups:off,preset_servers:off,voice_messages:on", f.fixed)
    assertTrue(f.canonicalJson().startsWith("{\"calculator_disguise\":\"on\",\"calls\":\"on\""))
    assertContains(f.canonicalJson(), "\"profile_version\":1,")
    // an explicit ask and a missing switch give different profiles but the same fixed switches
    val missing = features("groups" to "off")
    val ask = features("groups" to "off", "files" to "ask")
    assertNotEquals(missing.profile, ask.profile)
    assertEquals(missing.fixed, ask.fixed)
    assertEquals("", features().fixed)
  }

  @Test
  fun featuresFailClosed() {
    val refused = listOf(
      { features("stories" to "on") },
      { features("groups" to "disabled") },
      { features("groups" to "OFF") },
      { features(version = JsonPrimitive(2)) },
      { features(version = JsonPrimitive(1.0)) },
      { features(version = JsonPrimitive("1")) },
      { Features.parse(buildJsonObject { put("groups", "off") }) },
      { Features.parse(buildJsonObject { put("profile_version", 1); put("groups", JsonNull) }) },
      { Features.parse(JsonNull) },
      { Features.parse(JsonArray(listOf(JsonPrimitive(1)))) },
    )
    for ((i, f) in refused.withIndex()) assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { f() }, "case $i")
  }

  @Test
  fun desktopOnlySwitchesInAPhoneFile() {
    for (name in Features.DESKTOP_ONLY) {
      assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { features(name to "on").checkClass(DeviceClass.PHONE) }, name)
      features(name to "off").checkClass(DeviceClass.PHONE)
      features(name to "ask").checkClass(DeviceClass.PHONE)
      features(name to "on").checkClass(DeviceClass.DESKTOP)
    }
  }

  @Test
  fun namesAsTheCoreAcceptsThem() {
    for (ok in listOf("TEST Anna Müller-Groß", "Dr Weber", "Kanzlei", "A", "a-b c", "Émile 2", "x".repeat(50))) {
      Directory.checkName("name", ok)
    }
    for (bad in listOf(
      "", "x".repeat(51), "Dr. Weber", " Anna", "Anna ", "Anna  Weber", "Anna--Weber", "Anna- -Weber", "-Anna", "Anna_1",
      "Anna@x", "Анна", "Anna Weber", "Anna\tWeber", "a,b", "a#b", "a'b",
    )) {
      assertRefused(RefusalReason.BAD_PAYLOAD, refusalsAsResult { Directory.checkName("name", bad) }, bad)
    }
    // a refusal never repeats the name
    val r = refusalsAsResult { Directory.checkName("name", "Dr. Weber") } as ActivationResult.Refused
    assertNotContains(r.detail, "Weber")
  }

  @Test
  fun theDirectoryShowsNoPersonalData() {
    val d = Directory.parse(buildJsonObject {
      put("directory_version", 1)
      put("set_id", "aeb81e590b9d74ff86fa2338ddfa1052")
      put("display_name", "TEST Anna Müller")
      put("role", "owner")
      putJsonArray("groups") { addJsonObject { put("name", "TEST Kanzlei"); put("link", "https://x/g#y"); put("direct_contacts", true) } }
    })
    for (secret in listOf("Anna", "Kanzlei", "https://x/g#y")) assertNotContains(d.toString() + d.groups.single().toString(), secret)
  }
}
