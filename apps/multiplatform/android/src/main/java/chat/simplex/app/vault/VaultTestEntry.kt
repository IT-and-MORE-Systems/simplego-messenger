package chat.simplex.app.vault

/**
 * The test entry of the Vault, reached through the activation provider (shell and root only), for debug
 * and staging builds only; with [enabled] false (every other build type) [handle] answers nothing and
 * [status] reports nothing.
 *
 * Methods (a path is a section, then folder names or `#id`, separated by `/`, for example
 * `Photos/Anna` or `Files/#12`):
 * - `vault_list [path]`: without a path the six sections with their counts, else the folders and items there;
 * - `vault_stats`: counts per section, sizes, the disappearing marks;
 * - `vault_mkdir <path>/<name>`: a new folder;
 * - `vault_mv`, `vault_cp` (extras `id`, `to`): move or copy a folder or item into the folder `to`;
 * - `vault_rename` (extras `id`, `name`), `vault_rm <id>`;
 * - `vault_autofile on|off` (the switch of the open root, only while unlocked; without an argument it is read);
 * - `vault_save` (extras `contact`, `item`, `to`): saves the attachment of chat item `item` of the
 *   conversation with contact `contact` by hand into `to`;
 * - `vault_read <id>`: reads the item through the viewer's stream and reports the byte count;
 * - B30: `vault_meta <id>` reads the metadata in memory and reports the mark and the kinds (never a value);
 *   `vault_clean <id>` removes it; `vault_hash <id>` reports the first 8 bytes of the SHA-256 of the
 *   content parts and, for a picture, of the decoded pixels; `vault_docs` the one-time move of documents;
 *   `vault_find <chat item id>` the items that are copies of that chat item; `vault_note <name>` (extra
 *   `text`) writes a text note; `vault_stream <id>` reads a core-encrypted item through the range reader
 *   of the player (tag checked, then ranges) and compares it with the core's own decryption (SHA-256, first
 *   8 bytes; the core's only up to the read limit).
 *
 * Output: ids, sections, counts, sizes and the disappearing mark, and folder names (on the test phones
 * those of the lab contacts and the test's own folders); never the content, a key or a blob name.
 */
class VaultTestEntry(
  private val enabled: Boolean,
  private val ready: () -> Unit,
  private val unlocked: () -> Boolean,
  private val copySetting: () -> Vault.CopySetting,
  private val save: (contactId: Long, chatItemId: Long, section: VaultSection?, folder: Long?) -> VaultItem,
) {
  fun handle(method: String, arg: String?, extras: Map<String, String>): String? {
    if (!enabled || !method.startsWith("vault_")) return null
    ready()
    return try {
      when (method) {
        "vault_list" -> list(arg)
        "vault_stats" -> stats()
        "vault_mkdir" -> {
          val path = arg ?: return "error: vault_mkdir needs a path"
          val cut = path.trimEnd('/').lastIndexOf('/')
          if (cut <= 0) return "error: vault_mkdir needs <section or folder>/<name>"
          val (section, parent) = resolve(path.substring(0, cut))
          "ok folder ${Vault.mkdir(section, parent, path.substring(cut + 1)).id}"
        }
        "vault_mv" -> {
          val id = extras["id"]?.toLongOrNull() ?: return "error: vault_mv needs id"
          val (section, folder) = resolve(extras["to"] ?: return "error: vault_mv needs to")
          Vault.move(id, folder, section)
          "ok"
        }
        "vault_cp" -> {
          val id = extras["id"]?.toLongOrNull() ?: return "error: vault_cp needs id"
          val (section, folder) = resolve(extras["to"] ?: return "error: vault_cp needs to")
          "ok copy ${Vault.copy(id, folder, section)}"
        }
        "vault_rename" -> {
          val id = extras["id"]?.toLongOrNull() ?: return "error: vault_rename needs id"
          Vault.rename(id, extras["name"] ?: return "error: vault_rename needs name")
          "ok"
        }
        "vault_rm" -> {
          Vault.delete(arg?.toLongOrNull() ?: return "error: vault_rm needs an id")
          "ok"
        }
        "vault_autofile" -> when (arg) {
          null, "" -> "autofile=" + if (copySetting().isOn()) "on" else "off"
          "on", "off" -> {
            if (!unlocked()) return "error: locked"
            if (copySetting().set(arg == "on")) "ok autofile=$arg" else "error: not stored"
          }
          else -> "error: vault_autofile needs on or off"
        }
        "vault_save" -> {
          val contact = extras["contact"]?.toLongOrNull() ?: return "error: vault_save needs contact"
          val item = extras["item"]?.toLongOrNull() ?: return "error: vault_save needs item"
          val to = extras["to"]?.let { resolve(it) }
          "ok item ${save(contact, item, to?.first, to?.second).id}"
        }
        "vault_meta" -> {
          val id = arg?.toLongOrNull() ?: return "error: vault_meta needs an id"
          val r = Vault.metadata(id) ?: return "error: too large"
          "ok mark=${markName(r.mark)} kinds=${MetaKind.of(r.kinds).joinToString(",") { it.name.lowercase() }.ifEmpty { "none" }} " +
            "fields=${r.fields.size} readable=${r.readable} cleanable=${r.cleanable} format=${r.format}"
        }
        "vault_clean" -> {
          val id = arg?.toLongOrNull() ?: return "error: vault_clean needs an id"
          val outcome = Vault.clean(id)
          val i = Vault.item(id)
          "ok ${outcome.name.lowercase()} mark=${markName(i?.metaMark ?: VaultMark.UNKNOWN)} size=${i?.size} format=${if (i?.format == VaultBlobFormat.CORE) "core" else "sealed"}"
        }
        "vault_hash" -> {
          val id = arg?.toLongOrNull() ?: return "error: vault_hash needs an id"
          val b = Vault.bytes(id) ?: return "error: too large"
          try {
            val content = VaultMeta.contentHash(b).copyOf(8).joinToString("") { "%02x".format(it) }
            val pixels = pixelHash(b)
            "ok content=$content" + (pixels?.let { " pixels=$it" } ?: "")
          } finally {
            b.fill(0)
          }
        }
        "vault_docs" -> {
          val m = Vault.documentsMove() ?: return "documents move: not run for this root (done before or the vault is closed)"
          "documents move: checked=${m.checked} moved=${m.moved} by_name=${m.byName}"
        }
        "vault_find" -> {
          val chatItem = arg?.toLongOrNull() ?: return "error: vault_find needs a chat item id"
          val found = Vault.byChatItem(chatItem)
          if (found.isEmpty()) "none" else found.joinToString("\n") { "item ${it.id} ${it.section.label} folder=${it.folder ?: "-"}" }
        }
        "vault_stream" -> {
          val id = arg?.toLongOrNull() ?: return "error: vault_stream needs an id"
          val t0 = System.currentTimeMillis()
          val r = Vault.coreReader(id) ?: return "error: not a core-encrypted item"
          val verifyMs = System.currentTimeMillis() - t0
          val md = java.security.MessageDigest.getInstance("SHA-256")
          r.use {
            val buf = ByteArray(200_000)
            var pos = 0L
            while (true) {
              val n = it.readAt(pos, buf, 0, buf.size)
              if (n <= 0) break
              md.update(buf, 0, n)
              pos += n
            }
            buf.fill(0)
          }
          val stream = md.digest().copyOf(8).joinToString("") { "%02x".format(it) }
          val core = Vault.bytes(id)?.let { b ->
            try { java.security.MessageDigest.getInstance("SHA-256").digest(b).copyOf(8).joinToString("") { "%02x".format(it) } } finally { b.fill(0) }
          }
          "ok verify_ms=$verifyMs size=${Vault.item(id)?.size} stream=$stream core=${core ?: "over the read limit"}" + (core?.let { " same=${if (it == stream) "yes" else "NO"}" } ?: "")
        }
        "vault_note" -> {
          val name = arg ?: return "error: vault_note needs a name"
          "ok note ${Vault.createNote(null, name, extras["text"] ?: "").id}"
        }
        "vault_read" -> {
          val id = arg?.toLongOrNull() ?: return "error: vault_read needs an id"
          var n = 0L
          Vault.read(id).use { s ->
            val buf = ByteArray(64 * 1024)
            while (true) {
              val r = s.read(buf)
              if (r < 0) break
              n += r
            }
            buf.fill(0)
          }
          "ok read $n bytes of ${Vault.item(id)?.size}"
        }
        else -> null
      }
    } catch (e: VaultException) {
      "error: ${e.message}"
    } catch (e: Exception) {
      "error: ${e.javaClass.simpleName}"
    }
  }

  fun status(): Map<String, String> {
    if (!enabled) return emptyMap()
    return mapOf("vault" to if (Vault.isOpen) "open" else "closed")
  }

  private fun list(path: String?): String {
    if (path.isNullOrBlank()) {
      val s = Vault.stats()
      return VaultSection.values().joinToString("\n") { "${it.label}: folders=${s.folders[it]} items=${s.items[it]}" }
    }
    val (section, folder) = resolve(path)
    val l = Vault.list(section, folder)
    val lines = mutableListOf("${section.label}${folder?.let { " folder $it" } ?: ""}: ${l.folders.size} folders, ${l.items.size} items")
    l.folders.forEach { f ->
      val inside = Vault.list(section, f.id)
      lines += "folder ${f.id} ${f.kind.name.lowercase()}${f.contactId?.let { " contact=$it" } ?: ""} name=${f.name} folders=${inside.folders.size} items=${inside.items.size}"
    }
    l.items.forEach { i ->
      lines += "item ${i.id} ${i.type.name.lowercase()} size=${i.size} blob_bytes=${i.blobLength} format=${if (i.format == VaultBlobFormat.CORE) "core" else "sealed"} " +
        "contact=${i.contactId ?: "-"} chat_item=${i.chatItemId ?: "-"} auto=${if (i.auto) "yes" else "no"} disappearing=${if (i.disappearing) "yes" else "no"} " +
        "mark=${markName(i.metaMark)} kinds=${MetaKind.of(i.metaKinds).joinToString(",") { it.name.lowercase() }.ifEmpty { "-" }}"
    }
    return lines.joinToString("\n")
  }

  private fun stats(): String {
    val s = Vault.stats()
    val lines = VaultSection.values().map { "${it.label}: folders=${s.folders[it]} items=${s.items[it]}" }.toMutableList()
    lines += "content_bytes=${s.contentBytes} blob_bytes=${s.blobBytes} index_bytes=${s.indexBytes} disappearing=${s.disappearing}"
    lines += "autofile=" + if (copySetting().isOn()) "on" else "off"
    return lines.joinToString("\n")
  }

  private fun markName(m: Int) = when (m) {
    VaultMark.CLEAN -> "clean"
    VaultMark.META -> "metadata"
    VaultMark.LOCATION -> "location"
    else -> "unknown"
  }

  /** The first 8 bytes of the SHA-256 of a picture's decoded pixels (in memory), or null if it is not a picture. */
  private fun pixelHash(b: ByteArray): String? {
    val bitmap = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size) ?: return null
    try {
      val px = IntArray(bitmap.width * bitmap.height)
      bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
      val md = java.security.MessageDigest.getInstance("SHA-256")
      val buf = java.nio.ByteBuffer.allocate(px.size * 4)
      buf.asIntBuffer().put(px)
      md.update(buf.array())
      return md.digest().copyOf(8).joinToString("") { "%02x".format(it) }
    } finally {
      bitmap.recycle()
    }
  }

  /** A path to its section and folder (null: the top of the section). */
  private fun resolve(path: String): Pair<VaultSection, Long?> {
    val parts = path.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) throw VaultException("empty path")
    val section = VaultSection.named(parts[0]) ?: throw VaultException("no such section")
    var folder: Long? = null
    for (p in parts.drop(1)) {
      folder = if (p.startsWith("#")) {
        val id = p.drop(1).toLongOrNull() ?: throw VaultException("bad folder id")
        val f = Vault.folder(id) ?: throw VaultException("no such folder")
        if (f.section != section) throw VaultException("the folder is in another section")
        id
      } else {
        Vault.list(section, folder).folders.firstOrNull { it.name == p }?.id ?: throw VaultException("no such folder")
      }
    }
    return section to folder
  }
}
