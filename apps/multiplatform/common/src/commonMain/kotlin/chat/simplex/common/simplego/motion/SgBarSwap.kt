package chat.simplex.common.simplego.motion

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Where a change of the main view stands. */
enum class SgSwapPhase { REST, INTO_BAR, OUT_OF_BAR }

/**
 * The change of the main view (template release 5): the old content goes back into the favourites bar, and when it
 * is gone, the new content comes out of it; never both at once. Only [shown] is composed. A tap during the movement
 * is taken: while the old content is on its way in, the newest choice comes out afterwards; while the new content
 * comes out, it turns round from where it is and the next one follows.
 *
 * The screen moves the content while [phase] is not [SgSwapPhase.REST] and says when a way is done. It keeps this
 * in its composition, so that a lock leaves nothing behind.
 */
@Stable
class SgBarSwap<K>(initial: K) {
  /** The view on screen. */
  var shown by mutableStateOf(initial)
    private set

  /** The view chosen last; it is [shown] once the movement is over. */
  var wanted by mutableStateOf(initial)
    private set

  var phase by mutableStateOf(SgSwapPhase.REST)
    private set

  /** Chooses [next]; the content moves. */
  fun choose(next: K) {
    wanted = next
    // On its way in, the newest choice comes out afterwards
    if (phase != SgSwapPhase.INTO_BAR && next != shown) phase = SgSwapPhase.INTO_BAR
  }

  /** Puts [next] there without a movement: under a page, a board or a conversation. */
  fun snap(next: K) {
    shown = next
    wanted = next
    phase = SgSwapPhase.REST
  }

  /** The content is gone into the bar: the newest choice takes its place and comes out. */
  fun inBar() {
    if (phase != SgSwapPhase.INTO_BAR) return
    shown = wanted
    phase = SgSwapPhase.OUT_OF_BAR
  }

  /** The content is out. */
  fun out() {
    if (phase == SgSwapPhase.OUT_OF_BAR) phase = SgSwapPhase.REST
  }
}
