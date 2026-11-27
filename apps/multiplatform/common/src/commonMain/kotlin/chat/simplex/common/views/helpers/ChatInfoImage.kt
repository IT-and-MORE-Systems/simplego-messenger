package chat.simplex.common.views.helpers

import androidx.compose.foundation.clickable
import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import chat.simplex.common.model.ChatInfo
import chat.simplex.common.model.peerTypeIcon
import chat.simplex.common.platform.*
import chat.simplex.common.ui.theme.*
import chat.simplex.res.*
import dev.icerock.moko.resources.ImageResource
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ChatInfoImage(chatInfo: ChatInfo, size: Dp, iconColor: Color = MaterialTheme.colors.secondaryVariant, shadow: Boolean = false, modifier: Modifier = Modifier) {
  val icon =
    when (chatInfo) {
      is ChatInfo.Group -> chatInfo.groupInfo.chatIconName
      is ChatInfo.Local -> MR.images.ic_avatar_folder
      is ChatInfo.Direct -> chatInfo.contact.chatIconName
      is ChatInfo.ContactRequest -> peerTypeIcon(chatInfo.contactRequest.profile.peerType)
      else -> MR.images.ic_account_circle_filled
    }
  ProfileImage(size, chatInfo.image, icon, if (chatInfo is ChatInfo.Local) NoteFolderIconColor else iconColor, modifier = modifier)
}

@Composable
fun IncognitoImage(size: Dp, iconColor: Color = MaterialTheme.colors.secondaryVariant, modifier: Modifier = Modifier) {
  Icon(
    painterResource(MR.images.ic_theater_comedy_filled), stringResource(MR.strings.incognito),
    modifier = modifier.size(size),
    iconColor
  )
}

@Composable
fun ProfileImage(
  size: Dp,
  image: String? = null,
  icon: ImageResource = MR.images.ic_account_circle_filled,
  color: Color = MaterialTheme.colors.secondaryVariant,
  backgroundColor: Color? = null,
  blurred: Boolean = false,
  async: Boolean = false,
  modifier: Modifier = Modifier
) {
  Box(modifier.size(size)) {
    if (image == null) {
      val iconToReplace = when (icon) {
        MR.images.ic_account_circle_filled -> AccountCircleFilled
        MR.images.ic_supervised_user_circle_filled -> SupervisedUserCircleFilled
        else -> null
      }
      if (iconToReplace != null) {
        if (backgroundColor != null) {
          Box(Modifier.size(size * 0.84f).align(Alignment.Center).background(backgroundColor, CircleShape))
        }
        Icon(
          iconToReplace,
          contentDescription = stringResource(MR.strings.icon_descr_profile_image_placeholder),
          tint = color,
          modifier = Modifier.fillMaxSize()
        )
      } else {
        Icon(
          painterResource(icon),
          contentDescription = stringResource(MR.strings.icon_descr_profile_image_placeholder),
          tint = color,
          modifier = Modifier.fillMaxSize()
        )
      }
    } else {
      if (async) {
        Base64AsyncImage(
          base64ImageString = image,
          contentDescription = stringResource(MR.strings.image_descr_profile_image),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().profileIconShape(size, blurred)
        )
      } else {
        val imageBitmap = base64ToBitmap(image)
        Image(
          bitmap = imageBitmap,
          contentDescription = stringResource(MR.strings.image_descr_profile_image),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().profileIconShape(size, blurred)
        )
      }
    }
  }
}

@Composable
fun ProfileImage(size: Dp, image: ImageResource) {
  Image(
    painterResource(image),
    stringResource(MR.strings.image_descr_profile_image),
    contentScale = ContentScale.Crop,
    modifier = ProfileIconModifier(size)
  )
}

private const val squareToCircleRatio = 0.935f

private const val radiusFactor = (1 - squareToCircleRatio) / 50

@Composable
fun ProfileIconModifier(size: Dp, blurred: Boolean = false): Modifier = Modifier.size(size).profileIconShape(size, blurred)

@Composable
private fun Modifier.profileIconShape(size: Dp, blurred: Boolean): Modifier {
  val percent = remember { appPreferences.profileImageCornerRadius.state }
  val r = max(0f, percent.value)
  val m1 = when {
    r >= 50 ->
      clip(CircleShape)
    r <= 0 ->
      insetTo(squareToCircleRatio)
    else -> {
      val ratio = squareToCircleRatio + r * radiusFactor
      insetTo(ratio).clip(RoundedCornerShape(size = size * ratio * r / 100))
    }
  }
  return if (blurred) m1.blur(size / 4) else m1
}

private fun Modifier.insetTo(ratio: Float): Modifier = layout { measurable, constraints ->
  val inset = ((constraints.maxWidth - constraints.maxWidth * ratio) / 2).roundToInt()
  val side = constraints.maxWidth - 2 * inset
  val placeable = measurable.measure(Constraints.fixed(side, side))
  layout(constraints.maxWidth, constraints.maxHeight) {
    placeable.place(inset, inset)
  }
}

@Composable
fun profileImageShape(image: String?, size: Dp): Shape {
  val percent = remember { appPreferences.profileImageCornerRadius.state }
  val r = max(0f, percent.value)
  return when {
    image == null || r >= 50 -> CircleShape
    r <= 0 -> InsetSquareShape(squareToCircleRatio, 0.dp)
    else -> {
      val ratio = squareToCircleRatio + r * radiusFactor
      InsetSquareShape(ratio, size * ratio * r / 100)
    }
  }
}

private class InsetSquareShape(private val ratio: Float, private val radius: Dp) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val inset = ((size.width - size.width * ratio) / 2).roundToInt().toFloat()
    return Outline.Rounded(RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(with(density) { radius.toPx() })))
  }
}

@Composable
fun AvatarClickArea(image: String?, size: Dp, modifier: Modifier, onClick: () -> Unit) {
  Box(modifier.clip(profileImageShape(image, size)).clickable(onClick = onClick))
}

@Preview
@Composable
fun PreviewChatInfoImage() {
  SimpleXTheme {
    ChatInfoImage(
      chatInfo = ChatInfo.Direct.sampleData,
      size = 46.dp,
      modifier = Modifier.centeredIn(55.dp)
    )
  }
}
