package chat.simplex.common.views.usersettings.networkAndServers

import SectionItemView
import SectionTextFooter
import SectionView
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chat.simplex.common.model.*
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.appPlatform
import chat.simplex.common.platform.chatModel
import chat.simplex.common.ui.theme.*
import chat.simplex.common.views.helpers.*
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch

/**
 * SimpleGo: the servers the profile uses, read only: one row per server with its role and a
 * masked host, and the existing server test with its result. Never a password, never a full
 * address. Loaded and tested without the chat console ([SimpleGoApi]).
 */
@Composable
fun SimpleGoServersSection() {
  val userId = chatModel.currentUser.value?.userId
  var servers by remember { mutableStateOf<List<SimpleGoServer>?>(null) }
  val results = remember { mutableStateMapOf<String, SimpleGoServerTest>() }
  val scope = rememberCoroutineScope()

  LaunchedEffect(userId) {
    if (userId == null) return@LaunchedEffect
    servers = SimpleGoApi.getUserServers(userId)?.let(::simpleGoActiveServers) ?: emptyList()
  }

  SectionView(stringResource(MR.strings.your_servers)) {
    val list = servers
    if (list != null && list.isEmpty()) {
      SectionItemView { Text(stringResource(MR.strings.sx_servers_none), color = MaterialTheme.colors.secondary) }
    }
    list?.forEach { server -> SimpleGoServerRow(server, results[server.address]) }
    if (!list.isNullOrEmpty() && userId != null) {
      val testing = results.values.any { it is SimpleGoServerTest.Running }
      SectionItemView(
        click = {
          scope.launch {
            list.forEach { server ->
              results[server.address] = SimpleGoServerTest.Running
              results[server.address] = try {
                SimpleGoApi.testServer(userId, server.address)?.let { SimpleGoServerTest.Failed(it.localizedDescription) } ?: SimpleGoServerTest.Passed
              } catch (e: Exception) {
                Log.e(TAG, "SimpleGoServersSection: test without a result")
                SimpleGoServerTest.Failed(generalGetString(MR.strings.smp_servers_test_failed))
              }
            }
          }
        },
        disabled = testing
      ) {
        Text(stringResource(MR.strings.sx_servers_test), color = if (testing) MaterialTheme.colors.secondary else MaterialTheme.colors.primary)
      }
    }
  }
  results.entries.filter { e -> servers?.any { it.address == e.key } == true }.forEach { (address, result) ->
    if (result is SimpleGoServerTest.Failed) {
      SectionTextFooter("${simpleGoMaskedHost(address)}: ${result.text}")
    }
  }
}

@Composable
private fun SimpleGoServerRow(server: SimpleGoServer, result: SimpleGoServerTest?) {
  SectionItemView {
    Column(Modifier.weight(1f)) {
      Text(
        stringResource(if (server.protocol == ServerProtocol.SMP) MR.strings.sx_server_role_messages else MR.strings.sx_server_role_files),
        color = MaterialTheme.colors.onBackground
      )
      Text(simpleGoMaskedHost(server.address), color = MaterialTheme.colors.secondary, fontSize = 14.sp)
    }
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
      when (result) {
        SimpleGoServerTest.Running -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        SimpleGoServerTest.Passed -> Icon(painterResource(MR.images.ic_check), stringResource(MR.strings.sx_server_test_passed), tint = SimplexGreen)
        is SimpleGoServerTest.Failed -> Icon(painterResource(MR.images.ic_error), stringResource(MR.strings.smp_servers_test_failed), tint = MaterialTheme.colors.error)
        null -> {}
      }
    }
  }
}

data class SimpleGoServer(val protocol: ServerProtocol, val address: String)

sealed class SimpleGoServerTest {
  object Running : SimpleGoServerTest()
  object Passed : SimpleGoServerTest()
  data class Failed(val text: String) : SimpleGoServerTest()
}

/** The servers the profile uses: enabled, not deleted, without an operator or of an enabled operator. */
fun simpleGoActiveServers(groups: List<UserOperatorServers>): List<SimpleGoServer> =
  groups.filter { it.operator == null || it.operator.enabled }.flatMap { g ->
    g.smpServers.filter { it.enabled && !it.deleted }.map { SimpleGoServer(ServerProtocol.SMP, it.server) } +
      g.xftpServers.filter { it.enabled && !it.deleted }.map { SimpleGoServer(ServerProtocol.XFTP, it.server) }
  }

/**
 * The first host of a server address with only the first and the last four characters of its
 * name, for example "abcd...wxyz.onion"; never the fingerprint, the password or the port.
 */
fun simpleGoMaskedHost(address: String): String {
  val hosts = address.substringAfter('@', "")
  val host = hosts.substringBefore(',').substringBefore(':').trim()
  val suffix = if (host.endsWith(".onion")) ".onion" else ""
  val name = host.removeSuffix(suffix)
  return if (name.length <= 8) "...$suffix" else "${name.take(4)}...${name.takeLast(4)}$suffix"
}

/**
 * The host of a server address wherever a screen or an alert shows one: masked on Android
 * ([simpleGoMaskedHost]), the first host as upstream on the desktop, which keeps the upstream
 * server screen.
 */
fun simpleGoShownHost(address: String, masked: Boolean = appPlatform.isAndroid): String =
  if (masked) simpleGoMaskedHost(address) else ServerAddress.parseServerAddress(address)?.hostnames?.firstOrNull() ?: address

/** A full server address where upstream shows one: only the masked host on Android, unchanged on the desktop. */
fun simpleGoShownAddress(address: String, masked: Boolean = appPlatform.isAndroid): String =
  if (masked) simpleGoMaskedHost(address) else address
