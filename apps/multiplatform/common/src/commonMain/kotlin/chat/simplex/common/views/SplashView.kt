package chat.simplex.common.views

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import chat.simplex.common.ui.theme.SimpleGoMark
import chat.simplex.common.ui.theme.SimpleGoWordmark

@Composable
fun SplashView(nonTransparent: Boolean = false) {
  Surface(
    Modifier
      .fillMaxSize(),
    color = if (nonTransparent) MaterialTheme.colors.background.copy(1f) else MaterialTheme.colors.background,
    contentColor = LocalContentColor.current
  ) {
    // SimpleGo: our mark and wordmark instead of SimpleX's logo
    Column(
      Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      SimpleGoMark(88.dp)
      SimpleGoWordmark(30.dp)
    }
  }
}
