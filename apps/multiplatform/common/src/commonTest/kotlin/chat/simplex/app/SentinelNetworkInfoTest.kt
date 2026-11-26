package chat.simplex.app

import chat.simplex.common.model.SentinelNetworkInfo
import chat.simplex.common.model.UserNetworkInfo
import chat.simplex.common.model.UserNetworkType
import kotlin.test.Test
import kotlin.test.assertEquals

class SentinelNetworkInfoTest {
  private val all = UserNetworkType.entries.flatMap { t -> listOf(UserNetworkInfo(t, online = true), UserNetworkInfo(t, online = false)) }

  @Test
  fun otherNetworkModesReportAndroidsStateUnchanged() {
    for (info in all) assertEquals(info, SentinelNetworkInfo.forCore(info, torOnly = false))
  }

  @Test
  fun torOnlyKeepsAnOnlineState() {
    for (info in all.filter { it.online }) assertEquals(info, SentinelNetworkInfo.forCore(info, torOnly = true))
  }

  @Test
  fun torOnlyReportsNoNetworkAsOtherOnline() {
    assertEquals(UserNetworkInfo(UserNetworkType.OTHER, online = true), SentinelNetworkInfo.forCore(UserNetworkInfo(UserNetworkType.NONE, online = false), torOnly = true))
  }

  @Test
  fun torOnlyReportsAnOfflineNetworkOnlineWithItsType() {
    for (type in listOf(UserNetworkType.CELLULAR, UserNetworkType.WIFI, UserNetworkType.ETHERNET, UserNetworkType.OTHER)) {
      assertEquals(UserNetworkInfo(type, online = true), SentinelNetworkInfo.forCore(UserNetworkInfo(type, online = false), torOnly = true))
    }
  }
}
