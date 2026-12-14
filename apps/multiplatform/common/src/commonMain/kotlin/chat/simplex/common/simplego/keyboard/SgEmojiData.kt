package chat.simplex.common.simplego.keyboard

/**
 * B33: the emojis of the palette, in our own table. The Phone's own list is not in the handover's
 * sources, so the set is Unicode's, in the order of Android's emoji picker data (androidx emoji2
 * emojipicker 1.4.0, Apache 2.0), split into the Phone's categories by Unicode subgroup: faces (smileys,
 * cat and monkey faces), hands (hands and the flexed arm), hearts, celebrations (Unicode "event"),
 * animals, food (all of "Food & Drink"), sport (Unicode "award-medal" and "sport"), flags. A trailing
 * `~` marks an emoji that has the five skin tones. Generated once; edit by hand from here on.
 */
internal object SgEmojiData {
  const val FACES = "😀 😃 😄 😁 😆 😅 😂 🤣 😭 😉 😗 😙 😚 😘 🥰 😍 🤩 🥳 🫠 🙃 🙂 🥲 🥹 😊 ☺️ 😌 😏 😴 😪 🤤 😋 😛 😝 😜 🤪 🥴 😔 🥺 😬 🫥 😑 😐 😶 😶‍🌫️ 🤐 🫡 🤔 🤫 🫢 🤭 🥱 🤗 🫣 😱 🤨 🧐 😒 🙄 😮‍💨 😤 😠 😡 🤬 😞 😓 😟 😥 😢 ☹️ 🙁 🫤 😕 😰 😨 😧 😦 😮 😯 😲 😳 🤯 😖 😣 😩 😫 😵 😵‍💫 🫨 🥶 🥵 🤢 🤮 🤧 🤒 🤕 😷 🤥 😇 🤠 🤑 🤓 😎 🥸 🤡 😈 👿 👻 🎃 💩 🤖 👽 👾 🌛 🌜 🌚 🌝 🌞 ☠️ 👹 👺 🙈 🙉 🙊 😺 😸 😹 😻 😼 😽 🙀 😿 😾"
  const val HANDS = "💪~ 👏~ 👍~ 👎~ 🫶~ 🙌~ 👐~ 🤲~ 🤝~ 🤜~ 🤛~ ✊~ 👊~ 🫳~ 🫴~ 🫱~ 🫲~ 🫸~ 🫷~ 👋~ 🤚~ 🖐️~ ✋~ 🖖~ 🤟~ 🤘~ ✌️~ 🤞~ 🫰~ 🤙~ 🤌~ 🤏~ 👌~ 🫵~ 👉~ 👈~ ☝️~ 👆~ 👇~ 🖕~ ✍️~ 🤳~ 🙏~ 💅~"
  const val HEARTS = "❤️ 🧡 💛 💚 🩵 💙 💜 🤎 🖤 🩶 🤍 🩷 💘 💝 💖 💗 💓 💞 💕 💌 💟 ♥️ ❣️ ❤️‍🩹 💔 ❤️‍🔥 💋"
  const val CELEBRATIONS = "🎉 🎊 🎈 🎂 🎀 🎁 🎇 🎆 🧨 🧧 🪔 🪅 🪩 🎐 🎏 🎎 🎑 🎍 🎋 🎄 🎃 🎗️"
  const val ANIMALS = "🙈 🙉 🙊 🐵 🦁 🐯 🐱 🐶 🐺 🐻 🐻‍❄️ 🐨 🐼 🐹 🐭 🐰 🦊 🦝 🐮 🐷 🐽 🐗 🦓 🦄 🐴 🫎 🐲 🦎 🐉 🦖 🦕 🐢 🐊 🐍 🐸 🐇 🐁 🐀 🐈 🐈‍⬛ 🐩 🐕 🦮 🐕‍🦺 🐖 🐎 🫏 🐄 🐂 🐃 🦬 🐏 🐑 🐐 🦌 🦙 🦥 🦘 🐘 🦣 🦏 🦛 🦒 🐆 🐅 🐒 🦍 🦧 🐪 🐫 🐿️ 🦫 🦨 🦡 🦔 🦦 🦇 🪽 🪶 🐦 🐦‍⬛ 🐓 🐔 🐣 🐤 🐥 🦅 🦉 🦜 🕊️ 🦤 🦢 🦆 🪿 🦩 🦚 🦃 🐧 🦭 🦈 🐬 🐋 🐳 🐟 🐠 🐡 🦐 🦞 🦀 🦑 🐙 🪼 🦪 🪸 🦂 🕷️ 🕸️ 🐚 🐌 🐜 🦗 🪲 🦟 🪳 🪰 🐝 🐞 🦋 🐛 🪱 🦠 🐾"
  const val FOOD = "🍓 🍒 🍎 🍉 🍑 🍊 🥭 🍍 🍌 🍋 🍈 🍏 🍐 🥝 🫒 🫐 🍇 🥥 🍅 🌶️ 🫚 🥕 🍠 🧅 🌽 🥦 🥒 🥬 🫛 🫑 🥑 🍆 🧄 🥔 🫘 🌰 🥜 🍞 🫓 🥐 🥖 🥯 🧇 🥞 🍳 🥚 🧀 🥓 🥩 🍗 🍖 🍔 🌭 🥪 🥨 🍟 🍕 🫔 🌮 🌯 🥙 🧆 🥘 🍝 🥫 🫕 🥣 🥗 🍲 🍛 🍜 🦪 🦞 🍣 🍤 🥡 🍚 🍱 🥟 🍢 🍙 🍘 🍥 🍡 🥠 🥮 🍧 🍨 🍦 🥧 🍰 🍮 🎂 🧁 🍭 🍬 🍫 🍩 🍪 🍯 🧂 🧈 🍿 🧊 🫙 🥤 🧋 🧃 🥛 🍼 🍵 ☕ 🫖 🧉 🍺 🍻 🥂 🍾 🍷 🥃 🫗 🍸 🍹 🍶 🥢 🍴 🥄 🔪 🍽️"
  const val SPORT = "🥇 🥈 🥉 🏅 🎖️ 🏆 ⚽ ⚾ 🥎 🏀 🏐 🏈 🏉 🥅 🎾 🏸 🥍 🏏 🏑 🏒 🥌 🛷 🎿 ⛸️ 🛼 🩰 🛹 ⛳ 🎯 🏹 🥏 🪃 🪁 🎣 🤿 🩱 🎽 🥋 🥊 🎱 🏓 🎳"
  const val FLAGS = "🏁 🚩 🎌 🏴 🏳️ 🏳️‍🌈 🏳️‍⚧️ 🏴‍☠️ 🇦🇨 🇦🇩 🇦🇪 🇦🇫 🇦🇬 🇦🇮 🇦🇱 🇦🇲 🇦🇴 🇦🇶 🇦🇷 🇦🇸 🇦🇹 🇦🇺 🇦🇼 🇦🇽 🇦🇿 🇧🇦 🇧🇧 🇧🇩 🇧🇪 🇧🇫 🇧🇬 🇧🇭 🇧🇮 🇧🇯 🇧🇱 🇧🇲 🇧🇳 🇧🇴 🇧🇶 🇧🇷 🇧🇸 🇧🇹 🇧🇻 🇧🇼 🇧🇾 🇧🇿 🇨🇦 🇨🇨 🇨🇩 🇨🇫 🇨🇬 🇨🇭 🇨🇮 🇨🇰 🇨🇱 🇨🇲 🇨🇳 🇨🇴 🇨🇵 🇨🇷 🇨🇺 🇨🇻 🇨🇼 🇨🇽 🇨🇾 🇨🇿 🇩🇪 🇩🇬 🇩🇯 🇩🇰 🇩🇲 🇩🇴 🇩🇿 🇪🇦 🇪🇨 🇪🇪 🇪🇬 🇪🇭 🇪🇷 🇪🇸 🇪🇹 🇪🇺 🇫🇮 🇫🇯 🇫🇰 🇫🇲 🇫🇴 🇫🇷 🇬🇦 🇬🇧 🇬🇩 🇬🇪 🇬🇫 🇬🇬 🇬🇭 🇬🇮 🇬🇱 🇬🇲 🇬🇳 🇬🇵 🇬🇶 🇬🇷 🇬🇸 🇬🇹 🇬🇺 🇬🇼 🇬🇾 🇭🇰 🇭🇲 🇭🇳 🇭🇷 🇭🇹 🇭🇺 🇮🇨 🇮🇩 🇮🇪 🇮🇱 🇮🇲 🇮🇳 🇮🇴 🇮🇶 🇮🇷 🇮🇸 🇮🇹 🇯🇪 🇯🇲 🇯🇴 🇯🇵 🇰🇪 🇰🇬 🇰🇭 🇰🇮 🇰🇲 🇰🇳 🇰🇵 🇰🇷 🇰🇼 🇰🇾 🇰🇿 🇱🇦 🇱🇧 🇱🇨 🇱🇮 🇱🇰 🇱🇷 🇱🇸 🇱🇹 🇱🇺 🇱🇻 🇱🇾 🇲🇦 🇲🇨 🇲🇩 🇲🇪 🇲🇫 🇲🇬 🇲🇭 🇲🇰 🇲🇱 🇲🇲 🇲🇳 🇲🇴 🇲🇵 🇲🇶 🇲🇷 🇲🇸 🇲🇹 🇲🇺 🇲🇻 🇲🇼 🇲🇽 🇲🇾 🇲🇿 🇳🇦 🇳🇨 🇳🇪 🇳🇫 🇳🇬 🇳🇮 🇳🇱 🇳🇴 🇳🇵 🇳🇷 🇳🇺 🇳🇿 🇴🇲 🇵🇦 🇵🇪 🇵🇫 🇵🇬 🇵🇭 🇵🇰 🇵🇱 🇵🇲 🇵🇳 🇵🇷 🇵🇸 🇵🇹 🇵🇼 🇵🇾 🇶🇦 🇷🇪 🇷🇴 🇷🇸 🇷🇺 🇷🇼 🇸🇦 🇸🇧 🇸🇨 🇸🇩 🇸🇪 🇸🇬 🇸🇭 🇸🇮 🇸🇯 🇸🇰 🇸🇱 🇸🇲 🇸🇳 🇸🇴 🇸🇷 🇸🇸 🇸🇹 🇸🇻 🇸🇽 🇸🇾 🇸🇿 🇹🇦 🇹🇨 🇹🇩 🇹🇫 🇹🇬 🇹🇭 🇹🇯 🇹🇰 🇹🇱 🇹🇲 🇹🇳 🇹🇴 🇹🇷 🇹🇹 🇹🇻 🇹🇼 🇹🇿 🇺🇦 🇺🇬 🇺🇲 🇺🇳 🇺🇸 🇺🇾 🇺🇿 🇻🇦 🇻🇨 🇻🇪 🇻🇬 🇻🇮 🇻🇳 🇻🇺 🇼🇫 🇼🇸 🇽🇰 🇾🇪 🇾🇹 🇿🇦 🇿🇲 🇿🇼 🏴󠁧󠁢󠁥󠁮󠁧󠁿 🏴󠁧󠁢󠁳󠁣󠁴󠁿 🏴󠁧󠁢󠁷󠁬󠁳󠁿"
}
