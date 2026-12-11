package chat.simplex.app.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.ExifInterface
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import chat.simplex.app.unlock.LockLog
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.ChatItem
import chat.simplex.common.simplego.*
import chat.simplex.common.simplego.VaultListing as UiListing
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.SimpleGoDesignIcons
import chat.simplex.common.ui.theme.SimpleGoIconView
import chat.simplex.common.ui.theme.SimpleGoIcons
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.LinkedHashMap

/**
 * The Vault of the open root for the screens of the common module (B30): [Vault] in the words of
 * [SimpleGoVaultBackend]. Pictures are decoded in memory and kept in a small cache in memory only (never
 * on disk; emptied when the Vault closes). Videos and sounds play from memory (a core-encrypted item, up
 * to the read limit) or from a decrypting reader (an item in the Vault's own format, at any size, chunk by
 * chunk); nothing decrypted is ever written to storage.
 */
object VaultBackend : SimpleGoVaultBackend {
  private fun section(a: VaultArea): VaultSection = VaultSection.of(a.code)!!

  private fun area(s: VaultSection): VaultArea = VaultArea.of(s.code)!!

  private fun entry(i: VaultItem) = VaultEntry(
    i.id, area(i.section), i.folder, i.name, VaultKind.of(i.type.code), i.size, i.receivedAt, i.contactId, i.disappearing,
    VaultMarkKind.of(i.metaMark), i.metaKinds, i.chatItemId != null,
  )

  private fun folderEntry(f: VaultFolder) = VaultFolderEntry(f.id, area(f.section), f.parent, f.name, f.kind == VaultFolderKind.CONTACT, Vault.countInside(f.id))

  override val isOpen: Boolean get() = Vault.isOpen

  override fun home(): VaultHome {
    val items = Vault.items()
    val counts = VaultArea.entries.associateWith { a -> items.count { it.section.code == a.code } }
    val located = items.filter { it.metaMark == VaultMark.LOCATION }.sortedByDescending { it.receivedAt }.map { entry(it) }
    val recent = items.filter { it.type != VaultItemType.NOTE }.sortedByDescending { it.receivedAt }.take(RECENT).map { entry(it) }
    return VaultHome(counts, located, recent)
  }

  override fun list(area: VaultArea, folder: Long?): UiListing {
    val l = Vault.list(section(area), folder)
    return UiListing(l.folders.map { folderEntry(it) }, l.items.map { entry(it) })
  }

  override fun entry(id: Long): VaultEntry? = Vault.item(id)?.let { entry(it) }

  override fun folder(id: Long): VaultFolderEntry? = Vault.folder(id)?.let { folderEntry(it) }

  override fun folders(area: VaultArea): List<VaultFolderEntry> = Vault.folders(section(area)).map { folderEntry(it) }

  override fun mkdir(area: VaultArea, parent: Long?, name: String): Long = Vault.mkdir(section(area), parent, name).id.also { changed() }

  override fun rename(id: Long, name: String) = Vault.rename(id, name).also { changed() }

  override fun move(id: Long, target: Long?, area: VaultArea) = Vault.move(id, target, section(area)).also { changed() }

  override fun copy(id: Long, target: Long?, area: VaultArea): Long = Vault.copy(id, target, section(area)).also { changed() }

  override fun delete(id: Long) = Vault.delete(id).also { changed() }

  override fun metadata(id: Long): VaultMetadata? = Vault.metadata(id)?.let { r ->
    VaultMetadata(r.format, r.readable, r.fields.map { VaultMetaField(VaultMetaKind.entries.first { k -> k.bit == it.kind.bit }, it.value) }, r.cleanable, r.orientation)
  }

  override fun clean(id: Long): VaultCleanOutcome = when (Vault.clean(id)) {
    Vault.CleanOutcome.CLEANED -> VaultCleanOutcome.CLEANED
    Vault.CleanOutcome.NOTHING -> VaultCleanOutcome.NOTHING
    Vault.CleanOutcome.NOT_POSSIBLE -> VaultCleanOutcome.NOT_POSSIBLE
  }.also { synchronized(cache) { cache.keys.removeAll { k -> k.first == id } } }

  override fun gridView(area: VaultArea): Boolean? = Vault.view(section(area))?.let { it == VaultIndex.VIEW_GRID }

  override fun setGridView(area: VaultArea, grid: Boolean) = Vault.setView(section(area), if (grid) VaultIndex.VIEW_GRID else VaultIndex.VIEW_LIST)

  override fun noteText(id: Long): String? {
    val b = Vault.bytes(id) ?: return null
    return try {
      String(b, Charsets.UTF_8)
    } finally {
      b.fill(0)
    }
  }

  override fun createNote(folder: Long?, name: String, text: String): Long = Vault.createNote(folder, name, text).id.also { changed() }

  override fun editNote(id: Long, text: String) = Vault.editNote(id, text).also { changed() }

  // Pictures, in memory only

  private const val RECENT = 5
  private const val CACHE_ITEMS = 120
  private val cache = object : LinkedHashMap<Pair<Long, Int>, ImageBitmap>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Long, Int>, ImageBitmap>?): Boolean = size > CACHE_ITEMS
  }
  private var cacheOf = false

  override fun picture(id: Long, maxPx: Int): ImageBitmap? {
    synchronized(cache) {
      // A closed Vault empties the cache
      if (!Vault.isOpen) {
        cache.clear()
        cacheOf = false
        return null
      }
      cacheOf = true
      cache[id to maxPx]?.let { return it }
    }
    val i = Vault.item(id) ?: return null
    val bitmap = when (i.type) {
      VaultItemType.PICTURE -> decodePicture(id, maxPx)
      VaultItemType.VIDEO -> videoFrame(id, maxPx)
      else -> null
    } ?: return null
    val image = bitmap.asImageBitmap()
    synchronized(cache) { cache[id to maxPx] = image }
    return image
  }

  private fun decodePicture(id: Long, maxPx: Int): Bitmap? {
    val b = Vault.bytes(id) ?: return null
    try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(b, 0, b.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
      var sample = 1
      while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
      val bitmap = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
      val orientation = try {
        ExifInterface(ByteArrayInputStream(b)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
      } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
      }
      return upright(bitmap, orientation)
    } catch (e: OutOfMemoryError) {
      return null
    } finally {
      b.fill(0)
    }
  }

  private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
    val m = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
      ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
      else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
  }

  private fun videoFrame(id: Long, maxPx: Int): Bitmap? {
    val source = mediaSource(id) ?: return null
    val r = MediaMetadataRetriever()
    try {
      r.setDataSource(source)
      val frame = r.getFrameAtTime(0) ?: return null
      val scale = maxPx.toFloat() / maxOf(frame.width, frame.height)
      return if (scale < 1f) Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true) else frame
    } catch (e: Exception) {
      return null
    } finally {
      runCatching { r.release() }
      runCatching { source.close() }
    }
  }

  override fun text(id: Long): String? {
    val i = Vault.item(id) ?: return null
    if (i.size > TEXT_LIMIT) return null
    val b = Vault.bytes(id) ?: return null
    return try {
      if (VaultContent.isText(b) && !VaultContent.isFormattedDocument(b)) String(b, Charsets.UTF_8) else null
    } finally {
      b.fill(0)
    }
  }

  private const val TEXT_LIMIT = 1024 * 1024

  // Players: from memory or a decrypting reader

  /**
   * The content of item [id] for a player: an item in the Vault's own format through its chunk reader (any
   * size), a core-encrypted one decrypted in memory up to the read limit; null if neither is possible.
   */
  private fun mediaSource(id: Long): MediaDataSource? {
    Vault.sealedReader(id)?.let { return ReaderSource(it) }
    // Over the read limit: the core's file by ranges, its tag checked in one pass first
    val i = Vault.item(id) ?: return null
    if (i.size > VaultMeta.LIMIT) return Vault.coreReader(id)?.let { CoreSource(it) }
    val b = Vault.bytes(id) ?: return null
    return MemorySource(b)
  }

  private class CoreSource(private val reader: chat.simplex.common.simplego.SimpleGoCryptoFileReader) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = reader.readAt(position, buffer, offset, size)
    override fun getSize(): Long = reader.size
    override fun close() = reader.close()
  }

  private class ReaderSource(private val reader: VaultCrypto.BlobReader) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = reader.readAt(position, buffer, offset, size)
    override fun getSize(): Long = reader.size
    override fun close() = reader.close()
  }

  private class MemorySource(private val data: ByteArray) : MediaDataSource() {
    @Volatile
    private var closed = false

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
      if (closed || position >= data.size) return -1
      val n = minOf(size.toLong(), data.size - position).toInt()
      System.arraycopy(data, position.toInt(), buffer, offset, n)
      return n
    }

    override fun getSize(): Long = data.size.toLong()

    override fun close() {
      closed = true
      data.fill(0)
    }
  }

  override fun playable(id: Long): Boolean {
    val i = Vault.item(id) ?: return false
    if (i.type != VaultItemType.VIDEO && i.type != VaultItemType.AUDIO && i.type != VaultItemType.VOICE) return false
    // Every size: from memory, the Vault's chunk reader, or the core's file by ranges
    return true
  }

  @Composable
  override fun Player(id: Long, video: Boolean, modifier: Modifier) {
    val player = remember(id) { mutableStateOf<MediaPlayer?>(null) }
    val failed = remember(id) { mutableStateOf(false) }
    val playing = remember(id) { mutableStateOf(false) }
    val position = remember(id) { mutableStateOf(0) }
    val duration = remember(id) { mutableStateOf(0) }
    val surface = remember(id) { mutableStateOf<Surface?>(null) }
    val ratio = remember(id) { mutableStateOf(16f / 9f) }
    DisposableEffect(id) {
      onDispose {
        player.value?.let { p -> runCatching { p.stop() }; runCatching { p.release() } }
        player.value = null
        surface.value?.release()
      }
    }
    LaunchedEffect(id) {
      val source = withContext(Dispatchers.IO) { runCatching { mediaSource(id) }.getOrNull() }
      if (source == null) {
        failed.value = true
        return@LaunchedEffect
      }
      val p = MediaPlayer()
      try {
        p.setDataSource(source)
        withContext(Dispatchers.IO) { p.prepare() }
        duration.value = p.duration.coerceAtLeast(0)
        if (p.videoWidth > 0 && p.videoHeight > 0) ratio.value = p.videoWidth.toFloat() / p.videoHeight
        p.setOnCompletionListener { playing.value = false }
        player.value = p
      } catch (e: Exception) {
        LockLog.i("vault: the player could not open an item: ${e.javaClass.simpleName}")
        runCatching { p.release() }
        runCatching { source.close() }
        failed.value = true
      }
    }
    LaunchedEffect(player.value, surface.value) {
      val p = player.value ?: return@LaunchedEffect
      surface.value?.let { runCatching { p.setSurface(it) } }
    }
    LaunchedEffect(playing.value) {
      while (playing.value && isActive) {
        player.value?.let { position.value = runCatching { it.currentPosition }.getOrDefault(0) }
        delay(200)
      }
    }
    fun toggle() {
      val p = player.value ?: return
      if (p.isPlaying) {
        p.pause()
        playing.value = false
      } else {
        p.start()
        playing.value = true
      }
    }
    val play = stringResource(MR.strings.sx_vault_play)
    val pause = stringResource(MR.strings.sx_vault_pause)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
      if (failed.value) {
        Text(stringResource(MR.strings.sx_vault_cannot_play), style = simpleGoTextStyle(14f, SimpleGo.Secondary))
        return@Column
      }
      if (video) {
        Box(
          Modifier
            .fillMaxWidth()
            .aspectRatio(ratio.value)
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Color.Black)
            .pointerInput(id) { detectTapGesturesCompat { toggle() } }
        ) {
          AndroidView(factory = { ctx ->
            TextureView(ctx).apply {
              surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                  surface.value = Surface(st)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                  player.value?.let { runCatching { it.setSurface(null) } }
                  surface.value?.release()
                  surface.value = null
                  return true
                }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
              }
            }
          }, modifier = Modifier.fillMaxSize())
        }
      }
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
          Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(SimpleGo.Surface)
            .semantics { contentDescription = if (playing.value) pause else play }
            .clickable(enabled = player.value != null, role = Role.Button) { toggle() },
          contentAlignment = Alignment.Center
        ) {
          SimpleGoIconView(if (playing.value) SimpleGoIcons.Pause else SimpleGoIcons.Play, 22.dp, SimpleGo.Gold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val d = duration.value.coerceAtLeast(1)
          Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(SimpleGo.Hairline)) {
            Box(Modifier.fillMaxWidth((position.value.toFloat() / d).coerceIn(0f, 1f)).fillMaxHeight().background(SimpleGo.Gold))
          }
          Text("${time(position.value)} / ${time(duration.value)}", style = simpleGoTextStyle(14f, SimpleGo.SecondaryStrong, FontWeight.Medium))
        }
      }
    }
  }

  private fun time(ms: Int): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
  }

  // The chat

  override fun place(chatItemId: Long): VaultPlace? {
    if (!Vault.isOpen) return null
    val i = Vault.byChatItem(chatItemId).firstOrNull() ?: return null
    return VaultPlace(i.id, area(i.section), i.folder?.let { Vault.folder(it)?.name })
  }

  override fun suggestedArea(chat: ChatInfo, item: ChatItem): VaultArea? {
    val f = item.file ?: return null
    if (f.fileSource?.cryptoArgs == null) return null
    return Vault.suggestedSection(chat, item)?.let { area(it) }
  }

  override fun saveFromChat(chat: ChatInfo, item: ChatItem, area: VaultArea, folder: Long?): Long = Vault.save(chat, item, section(area), folder).id

  private fun changed() = SimpleGoVault.changed()
}

/** The tap on a video toggles it. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTapGesturesCompat(onTap: () -> Unit) =
  detectTapGestures(onTap = { onTap() })
