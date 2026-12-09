package chat.simplex.common.model

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * SimpleGo: the pending contact request to the support address of the activation file, set by
 * the app (there is no built-in support address).
 * While it waits for the support to accept it, the chat list shows it calmly as "waiting for
 * confirmation". The support address itself is never in the UI.
 */
object SimpleGoSupport {
  const val LOCAL_NAME = "SimpleGo Support"

  /** The connection id of the pending support request, if there is one. */
  val pendingConnectionId: MutableState<Long?> = mutableStateOf(null)
}
