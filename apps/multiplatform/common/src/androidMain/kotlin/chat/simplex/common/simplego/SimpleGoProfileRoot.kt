package chat.simplex.common.simplego

/**
 * The storage root the core uses on Android: the name N of the database set `N_chat.db` and
 * `N_agent.db` in the data directory and of its files directories `N/app_files` and `N/temp_files`.
 * The default is upstream's layout ("files"). The Android lock sets it before it starts the core on a
 * root; it is only kept in memory. The desktop has no such setting.
 */
object SimpleGoProfileRoot {
  const val DEFAULT = "files"

  @Volatile
  var name: String = DEFAULT
}
