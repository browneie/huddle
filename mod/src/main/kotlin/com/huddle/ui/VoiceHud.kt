package com.huddle.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.huddle.LinkConfig
import com.huddle.LinkState
import org.polyfrost.compose.composables.PolyBox
import org.polyfrost.compose.composables.PolyCanvas
import org.polyfrost.compose.composables.PolyColumn
import org.polyfrost.compose.composables.PolyModifier
import org.polyfrost.compose.composables.PolyRow
import org.polyfrost.compose.composables.PolyText
import org.polyfrost.compose.composables.align
import org.polyfrost.compose.composables.background
import org.polyfrost.compose.composables.padding
import org.polyfrost.compose.composables.size
import org.polyfrost.compose.layout.PolyAlign
import org.polyfrost.compose.render.FilterQuality
import org.polyfrost.compose.render.PolyBitmap
import org.polyfrost.compose.render.PolyColor
import org.polyfrost.compose.render.RenderContext
import org.polyfrost.oneconfig.api.hud.v1.Hud
import org.polyfrost.oneconfig.api.hud.v1.HudManager

/**
 * The voice overlay as a OneConfig HUD, drawn with the same toolkit as Poly+'s party voice HUD. Move,
 * scale, restyle and hide it in OneConfig's HUD editor; its Show Background and Shadow settings apply here.
 * Styled after Discord's own in-game overlay: round avatars and a dark pill per name.
 */
class VoiceHud : Hud("huddle_voice", "Huddle Voice", Category.INFO) {

    override val description: String get() = "Who's in your Discord call, and who's muted, deafened, talking or live."

    private var voice by mutableStateOf<LinkState.Voice?>(null)
    private var avatarVersion by mutableStateOf(0)
    private val bitmaps = HashMap<String, PolyBitmap?>()

    override fun update(): Boolean {
        var next = if (LinkConfig.enabled && LinkConfig.voiceOverlay) LinkState.voice() else null
        if (next == null && HudManager.isEditing) next = SAMPLE
        val pictures = LinkState.avatarVersion()
        if (next === voice && pictures == avatarVersion) return false
        voice = next
        avatarVersion = pictures
        return true
    }

    override fun updateFrequency(): Long = 100_000_000L // 100 ms, like Poly+'s

    override fun shouldShow(): Boolean = voice != null

    override fun multipleInstancesAllowed(): Boolean = false

    override fun showByDefault(): Boolean = true

    override fun defaultPosition(): Pair<Float, Float> = 4f to 60f

    @Composable
    override fun Content() {
        val v = voice ?: return
        @Suppress("UNUSED_VARIABLE") val pictures = avatarVersion // redraw when an avatar arrives
        // no box behind the list: the HUD's background setting styles each name's pill instead
        PolyColumn(gap = 3f) {
            if (LinkConfig.voiceChannelName) {
                val header = if (v.guild.isEmpty()) v.channel else "${v.channel} · ${v.guild}"
                Label(header, MUTED, 9f)
            }
            for (m in v.members.take(MAX_ROWS)) Member(m)
            if (v.members.size > MAX_ROWS) Label("+${v.members.size - MAX_ROWS} more", MUTED, 9f)
        }
    }

    @Composable
    private fun Member(m: LinkState.Member) {
        val speaking = m.speaking && !m.muted && !m.serverMuted && !m.deafened && !m.serverDeafened
        PolyRow(gap = 4f) {
            if (LinkConfig.voiceAvatars) {
                // pass the picture itself, so its arrival redraws this avatar (Compose skips unchanged inputs)
                Avatar(bitmapFor(m.avatar), speaking)
            } else {
                PolyCanvas(PolyModifier.size(8f, ROW_H).align(PolyAlign.Left)) { x, y, _, h ->
                    val top = y + (h - 8f) / 2f
                    if (speaking) rect(x, top, 8f, 8f, GREEN, 4f) else rect(x + 1f, top + 1f, 6f, 6f, IDLE, 3f)
                }
            }
            // the name in a pill, like Discord's own overlay; Show Background, its color, radius and border
            // in the HUD editor's Style panel apply to it
            PolyRow(gap = 4f, modifier = hudBackground(PolyModifier.padding(horizontal = 5f, vertical = 2.5f)).align(PolyAlign.Left)) {
                Label(m.name, if (speaking) PolyColor.WHITE else TEXT, 11f)
                if (m.streaming) {
                    PolyBox(PolyModifier.background(RED, 3f).padding(horizontal = 3f, vertical = 1f).align(PolyAlign.Left)) {
                        Label("LIVE", PolyColor.WHITE, 8f)
                    }
                }
                val muted = m.muted || m.serverMuted
                val deaf = m.deafened || m.serverDeafened
                if (muted) Icon(MIC, if (m.serverMuted) RED else ICON)
                if (deaf) Icon(HEADPHONES, if (m.serverDeafened) RED else ICON)
            }
        }
    }

    /** Their profile picture in a circle, with a green ring while they talk. */
    @Composable
    private fun Avatar(bitmap: PolyBitmap?, speaking: Boolean) {
        PolyCanvas(PolyModifier.size(AVATAR, AVATAR).align(PolyAlign.Left)) { x, y, _, _ ->
            val inset = 1.5f
            val size = AVATAR - inset * 2
            if (bitmap != null) {
                save()
                clipRRect(x + inset, y + inset, size, size, size / 2f)
                image(bitmap, x + inset, y + inset, size, size, 0f, 0f, 1f, 1f, PolyColor.WHITE, FilterQuality.Medium)
                restore()
            } else {
                rect(x + inset, y + inset, size, size, IDLE, size / 2f)
            }
            if (speaking) rectStroke(x, y, AVATAR, AVATAR, GREEN, 1.5f, AVATAR / 2f)
        }
    }

    private fun bitmapFor(url: String): PolyBitmap? {
        if (url.isEmpty()) return null
        bitmaps[url]?.let { return it }
        val png = LinkState.avatar(url) ?: return null
        val decoded = try { PolyBitmap.decode(png) } catch (t: Throwable) { null }
        if (bitmaps.size > 128) bitmaps.clear()
        bitmaps[url] = decoded
        return decoded
    }

    /** Text that follows the Shadow setting in OneConfig's HUD editor (Style → Shadow). */
    @Composable
    private fun Label(text: String, color: PolyColor, size: Float) {
        PolyText(text, color = color, fontSize = size, shadow = showShadow, shadowColor = PolyColor(shadowColor),
            shadowOffset = maxOf(shadowOffsetX, 1f) * size / 12f, modifier = PolyModifier.align(PolyAlign.Left))
    }

    @Composable
    private fun Icon(art: Array<String>, color: PolyColor) {
        PolyCanvas(PolyModifier.size(9f, 9f).align(PolyAlign.Left)) { x, y, _, _ -> drawIcon(art, x, y, color) }
    }

    private fun RenderContext.drawIcon(art: Array<String>, x: Float, y: Float, color: PolyColor) {
        for ((row, line) in art.withIndex()) {
            for ((col, c) in line.withIndex()) if (c == '#') rect(x + col, y + row, 1f, 1f, color)
        }
        // the slash: red, with a dark edge so it reads on a red icon too
        for (i in 0 until 9) {
            if (i < 8) rect(x + i + 1, y + i, 1f, 1f, SLASH_EDGE)
            rect(x + i, y + i, 1f, 1f, RED)
        }
    }

    private companion object {
        const val MAX_ROWS = 12
        const val AVATAR = 17f
        const val ROW_H = 16f

        val TEXT = PolyColor(0xFFDCDDDE.toInt())
        val MUTED = PolyColor(0xFF96989D.toInt())
        val RED = PolyColor(0xFFED4245.toInt())
        val GREEN = PolyColor(0xFF3BA55C.toInt())
        val IDLE = PolyColor(0xFF4F545C.toInt())
        val ICON = PolyColor(0xFFB9BBBE.toInt())
        val SPEAKING_HOLE = PolyColor(0xFF1B1B21.toInt())
        val SLASH_EDGE = PolyColor(0xFF202225.toInt())

        val MIC = arrayOf(
            "...###...",
            "..#####..",
            "..#####..",
            "..#####..",
            "#.#####.#",
            "#..###..#",
            ".##...##.",
            "....#....",
            "..#####..",
        )
        val HEADPHONES = arrayOf(
            "..#####..",
            ".#.....#.",
            "#.......#",
            "#.......#",
            "#.......#",
            "###...###",
            "###...###",
            "###...###",
            ".##...##.",
        )

        /** Shown in the HUD editor when you're not in a call, so there's something to place. */
        val SAMPLE = LinkState.Voice("Voice Channel", "Discord", listOf(
            LinkState.Member("You", "", true, false, false, false, false, true, false),
            LinkState.Member("Muted friend", "", false, true, false, false, false, false, false),
            LinkState.Member("Deafened friend", "", false, true, true, false, false, false, false),
            LinkState.Member("Streaming friend", "", false, false, false, false, false, false, true),
        ))
    }
}
