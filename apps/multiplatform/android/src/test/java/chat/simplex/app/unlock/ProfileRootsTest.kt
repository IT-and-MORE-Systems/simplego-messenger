package chat.simplex.app.unlock

import java.io.File
import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A database key of the tests: the Base64 of a readable text, so that it is plainly no real key. */
internal fun fixtureKey(text: String): String = java.util.Base64.getEncoder().encodeToString(text.toByteArray())

/** Stands in for the core: a database set is two files of random bytes; it remembers the key and the user of each prefix. */
class FakeDatabases : RootDatabases {
  val keys = mutableMapOf<String, String>()
  val users = mutableMapOf<String, String?>()
  var fail = false
  private var counter = 0

  override fun create(prefix: String, key: String, profileName: String?): Boolean {
    if (fail) return false
    File("${prefix}_chat.db").writeBytes(ByteArray(4096).also { SecureRandom().nextBytes(it) })
    File("${prefix}_agent.db").writeBytes(ByteArray(4096).also { SecureRandom().nextBytes(it) })
    keys[prefix] = key
    users[prefix] = profileName
    return true
  }

  override fun randomKey(): String = "a2V5LSR7Y291bnRlcn0tcmFuZG9tLWZvci10ZXN0cw" + (counter++)
}

class ProfileRootsTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private val dbs = FakeDatabases()
  private fun roots() = ProfileRoots(tmp.root, dbs)
  private val key0 = fixtureKey("root-zero-key-for-the-tests")
  private val key1 = fixtureKey("root-one-key-for-the-tests")

  /** The names (relative paths) of everything in the data directory, with directories marked. */
  private fun names(): List<String> = tmp.root.walkTopDown().filter { it != tmp.root }.map {
    it.relativeTo(tmp.root).path.replace('\\', '/') + if (it.isDirectory) "/" else ""
  }.sorted().toList()

  @Test
  fun rootZeroKeepsUpstreamNamesAndRootOneHasTheSameShape() {
    val r = roots()
    assertEquals(File(tmp.root, "files").absolutePath, r.prefix(0))
    assertEquals(listOf("files_chat.db", "files_agent.db"), r.databaseFiles(0).map { it.name })
    assertEquals(listOf("store_chat.db", "store_agent.db"), r.databaseFiles(1).map { it.name })
    assertEquals(listOf("app_files", "temp_files"), r.directories(0).map { it.name })
    assertEquals("files", r.directories(0)[0].parentFile!!.name)
    assertEquals("store", r.directories(1)[0].parentFile!!.name)
  }

  @Test
  fun anUnusedRootLooksLikeAUsedOneInFileNamesAndCount() {
    val r = roots()
    assertTrue(r.createUnused(0))
    assertTrue(r.createUsed(1, key1, "Second"))
    val zero = names().filter { it.startsWith("files") }.map { it.removePrefix("files") }
    val one = names().filter { it.startsWith("store") }.map { it.removePrefix("store") }
    assertEquals(zero, one)
    assertEquals(r.recordFile(0).length(), r.recordFile(1).length())
    assertEquals(ProfileRoots.RECORD_BYTES.toLong(), r.recordFile(0).length())
    assertTrue(r.bothComplete())
    // The unused root's key was thrown away: nothing knows it, its record opens with no key
    assertNull(r.readState(0, key0))
    assertNull(r.readState(0, dbs.keys[r.prefix(0)]!!))
    assertEquals(RootState(), r.readState(1, key1))
  }

  @Test
  fun aRootRecordOpensOnlyWithItsKeyAndTellsNothingInItsName() {
    val r = roots()
    r.createUsed(0, key0, "First")
    r.writeState(0, key0, RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE))
    assertEquals(RootState(true, KeySlots.FLAG_ERASE, false), r.readState(0, key0))
    assertNull(r.readState(0, key1))
    val raw = r.recordFile(0).readBytes()
    r.writeState(0, key0, RootState())
    assertEquals(raw.size, r.recordFile(0).readBytes().size)
    assertFalse("a new nonce every time", raw.contentEquals(r.recordFile(0).readBytes()))
  }

  @Test
  fun anExistingProfileWithoutARecordIsNeverDeletedAndGetsItsRecordWhenOpened() {
    // The lab profile before this version: databases and files, no record
    val r = roots()
    val chat = File(tmp.root, "files_chat.db").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    File(tmp.root, "files_agent.db").writeBytes(byteArrayOf(4, 5, 6))
    val received = File(tmp.root, "files/app_files/photo.jpg").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(9)) }
    assertTrue(r.ensurePresent(0))
    assertArrayEquals(byteArrayOf(1, 2, 3), chat.readBytes())
    assertTrue(received.isFile)
    // Its record is random until it is opened, then it gets the default state under its key
    assertNull(r.readState(0, key0))
    assertEquals(RootState(), r.stateOrDefault(0, key0))
    assertEquals(RootState(), r.readState(0, key0))
    // The other root is created as an unused root
    assertTrue(r.ensurePresent(1))
    assertTrue(r.bothComplete())
    assertNull(dbs.users[r.prefix(1)])
  }

  @Test
  fun anUnusedRootReplacesEverythingTheRootHeld() {
    val r = roots()
    r.createUsed(1, key1, "Second")
    File(r.directories(1)[0], "received.bin").writeBytes(byteArrayOf(1))
    File(tmp.root, "store_chat.db-wal").writeBytes(byteArrayOf(1))
    assertTrue(r.createUnused(1))
    assertFalse(File(r.directories(1)[0], "received.bin").exists())
    assertFalse(File(tmp.root, "store_chat.db-wal").exists())
    assertNull(r.readState(1, key1))
    assertTrue(r.isComplete(1))
  }

  @Test
  fun aFailedProfileCreationLeavesAnUnusedRoot() {
    val r = roots()
    dbs.fail = true
    assertFalse(r.createUsed(1, key1, "Second"))
    assertNull(r.readState(1, key1))
  }

  @Test
  fun rootZerosOtherFilesAreNotTouched() {
    // Upstream keeps other things in "files" (the wallpapers): only the root's own directories go
    val r = roots()
    val wallpaper = File(tmp.root, "files/assets/wallpapers/w.jpg").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
    r.createUsed(0, key0, "First")
    r.createUnused(0)
    assertTrue(wallpaper.isFile)
  }

  /** Every file below the data directory with its content and time, except those of [except]. */
  private fun snapshot(except: (File) -> Boolean): Map<String, Pair<List<Byte>, Long>> =
    tmp.root.walkTopDown().filter { it.isFile && !except(it) }.associate {
      it.relativeTo(tmp.root).path.replace('\\', '/') to (it.readBytes().toList() to it.lastModified())
    }

  @Test
  fun deletingTheDatabaseOfRootOneTouchesNothingOfRootZero() {
    val r = roots()
    r.createUsed(0, key0, "First")
    r.createUsed(1, key1, "Second")
    r.writeState(0, key0, RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE))
    r.writeState(1, key1, RootState(emergencySet = true))
    // Root 0's files, journals and upstream's shared files in "files" (wallpapers, other app data)
    File(r.directories(0)[0], "photo.jpg").writeBytes(byteArrayOf(1, 2))
    File(r.directories(0)[1], "part.tmp").writeBytes(byteArrayOf(3))
    File(tmp.root, "files_chat.db-wal").writeBytes(byteArrayOf(4))
    File(tmp.root, "files/assets/wallpapers/w.jpg").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(5)) }
    File(tmp.root, "files/datastore/other.bin").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(6)) }
    // Root 1's files and journals
    File(r.directories(1)[0], "received.bin").writeBytes(byteArrayOf(7))
    File(r.directories(1)[1], "sending.tmp").writeBytes(byteArrayOf(8))
    File(tmp.root, "store_chat.db-wal").writeBytes(byteArrayOf(9))
    File(tmp.root, "store_agent.db.bak").writeBytes(byteArrayOf(10))
    val rootOneDir = File(tmp.root, "store")
    val ofRootOne = { f: File -> f.name.startsWith("store_") || f.startsWith(rootOneDir) }
    val before = snapshot(ofRootOne)
    val rootOneRecord = r.recordFile(1).readBytes()

    r.deleteDatabase(1)

    assertEquals(before, snapshot(ofRootOne))
    assertEquals(RootState(emergencySet = true, effect = KeySlots.FLAG_ERASE), r.readState(0, key0))
    assertTrue(r.isComplete(0))
    // Root 1: the databases with their journals and backups and the files are gone; its record and empty directories stay
    r.databaseFiles(1).forEach { db ->
      assertFalse(db.exists())
      ProfileRoots.SIDE_SUFFIXES.forEach { assertFalse(File(db.path + it).exists()) }
    }
    r.directories(1).forEach { assertTrue(it.isDirectory && it.list()!!.isEmpty()) }
    assertArrayEquals(rootOneRecord, r.recordFile(1).readBytes())
    assertEquals(RootState(emergencySet = true), r.readState(1, key1))
  }

  @Test
  fun theCoreDeletesTheStorageOnlyWhereTheRootHookDecides() {
    // The core's delete of the storage also removes the assets directory both roots share: every call goes through deleteChatStorage
    val common = File("../common/src/commonMain/kotlin")
    val calls = common.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
      f.readLines().mapIndexedNotNull { i, line -> if (line.contains("apiDeleteStorage()") && !line.contains("suspend fun apiDeleteStorage")) "${f.name}:${i + 1}" else null }
    }.toList()
    assertEquals(1, calls.size)
    val view = File(common, "chat/simplex/common/views/database/DatabaseView.kt").readText()
    val helper = view.substringAfter("suspend fun deleteChatStorage(").substringBefore("\nfun ")
    assertTrue(helper.contains("apiDeleteStorage()"))
    assertTrue(helper.contains("SimpleGoRootStorage.deleteOpenRoot"))
    // Upstream's delete of the fixed files directory and of the wallpapers runs only without the root hook
    val files = view.substringAfter("fun deleteChatDatabaseFilesAndState() {").substringBefore("DatabaseUtils.ksDatabasePassword.remove()")
    assertTrue(files.indexOf("if (deleteOpenRoot != null)") in 0 until files.indexOf("filesDir.deleteRecursively()"))
    assertTrue(files.indexOf("} else {") in 0 until files.indexOf("wallpapersDir.deleteRecursively()"))
  }

  @Test
  fun theCopyTagOfEitherRootHasTheSameSizeAndNoRootInClear() {
    // The tag is the root index sealed with AES-GCM under the key of the Keystore copy (a software key here)
    val key = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    fun seal(root: Int): ByteArray {
      val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
      c.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
      return c.iv + c.doFinal(byteArrayOf(root.toByte()))
    }
    val zero = seal(0)
    val one = seal(1)
    assertEquals(zero.size, one.size)
    ProfileRoots.NAMES.forEach { name ->
      assertFalse(String(zero, Charsets.ISO_8859_1).contains(name))
      assertFalse(String(one, Charsets.ISO_8859_1).contains(name))
    }
  }

  @Test
  fun nothingInThePreferencesNamesARoot() {
    // The only preference keys of the lock and the roots, and none of them names a root, an index or an emergency
    val keys = listOf("lock_mode", "keystore_copy_gone", "hard_lock_ended_ms", "keystore_copy_tag")
    val sources = listOf("HardLock.kt", "Roots.kt").map {
      File("src/main/java/chat/simplex/app/unlock/$it").readText()
    }
    val written = Regex("""const val [A-Z_]+ = "([a-z_]+)"""").findAll(sources.joinToString("\n")).map { it.groupValues[1] }
      .filter { it != "simplego_lock" && it != "databasePassword" }.toSet()
    assertEquals(keys.toSet(), written)
    written.forEach { k ->
      ProfileRoots.NAMES.forEach { name -> assertFalse(k.split('_').contains(name)) }
      assertFalse(k.contains("root") || k.contains("emergency") || k.contains("profile") || k.any { it.isDigit() })
    }
  }
}
