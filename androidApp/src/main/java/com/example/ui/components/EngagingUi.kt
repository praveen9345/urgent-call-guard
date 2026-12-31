package com.example.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ProtectionState
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure, unit-tested decisions for the engaging UI skin
 * (Calm Teal + Signal Orange, website theme). Skin only:
 * no protection logic lives here, blueprint core untouched.
 */
object UiSkinLogic {
    /** Elderly floor: main nav/action targets, dp (Sauce: links too small). */
    const val ELDERLY_MIN_TARGET_DP = 64
    /** Elderly floor: smallest helper text, sp (was 11-12, unreadable). */
    const val ELDERLY_MIN_HELPER_SP = 13f
    /** Card edge: 2dp teal border (>=3:1 vs page + card, WCAG 1.4.11)
     *  plus shadow — white card on pale page alone was 1.07:1, invisible
     *  to elderly eyes (contrast sensitivity falls with age). */
    const val CARD_BORDER_DP = 2
    const val CARD_ELEVATION_DP = 4
    const val TILE_BORDER_DP = 2
    const val TILE_HIGHLIGHT_BORDER_DP = 3

    /** Settings row emoji: picture + word, never colour/emoji alone. */
    fun emojiForSetting(key: String): String = when (key) {
        "missed_calls" -> "📞"; "window" -> "⏱️"; "apps" -> "📱"
        "language" -> "🌍"; "text_size" -> "🔠"; "loud" -> "🔊"
        "gentle" -> "🌙"; "health" -> "❤️"; "alerts" -> "🔔"
        "autostart" -> "🔄"; "family" -> "👨‍👩‍👧"; "duration" -> "⏰"
        "cooldown" -> "☕"; "restore" -> "🔇"; "test" -> "🔊"
        "battery" -> "🔋"; "retention" -> "🗂️"; "setup" -> "👋"
        "privacy" -> "🔒"; "rule" -> "🔔"; "more" -> "⚙️"
        else -> "⚙️"
    }

    /** One friendly emoji per protection state; word label always shown too. */
    fun emojiForState(state: ProtectionState): String = when (state) {
        ProtectionState.Ready -> "✅" // hero shows real logo, never shield
        ProtectionState.ProtectionOff -> "😴"
        ProtectionState.SetupRequired -> "👋"
        ProtectionState.CallProgress -> "📞"
        ProtectionState.EmergencyStarting -> "🔔"
        ProtectionState.EmergencyRinging -> "🔔"
        ProtectionState.Restoring -> "🌙"
        ProtectionState.Cooldown -> "☕"
        ProtectionState.Error -> "⚠️"
    }

    /** Setup step emoji (0 welcome .. 6 done); clamps out-of-range steps. */
    fun emojiForSetupStep(step: Int): String = when (step.coerceIn(0, 6)) {
        0 -> "👋"
        1 -> "👀"
        2 -> "🔊"
        3 -> "📱"
        4 -> "🔔"
        5 -> "🎉"
        else -> "✅"
    }

    /**
     * How-it-works strip highlight: 0 silent, 1 missed calls, 2 rings.
     * Real progress wins over the intro animation frame.
     */
    fun howHighlight(activeCount: Int, requiredCount: Int, introFrame: Int): Int = when {
        requiredCount > 0 && activeCount >= requiredCount -> 2
        activeCount > 0 -> 1
        else -> introFrame.coerceIn(0, 2)
    }

    /** Emoji glyph size that stays inside its badge at largest font scale. */
    fun emojiFontSizeSp(badgeSizeDp: Int, fontScale: Float): Float =
        badgeSizeDp * 0.52f / fontScale.coerceAtLeast(0.85f)

    /**
     * Test Protection can only pass with DND policy access, so Start/Retry
     * stay disabled until it is granted — never fail-after-tap (Sauce
     * UI/UX finding 2026-12-30). The warning card explains why + Allow.
     */
    fun testStartEnabled(dndAccessGranted: Boolean): Boolean = dndAccessGranted

    /** Text size (Settings only, never setup): default Large for elderly. */
    enum class TextSize(val scale: Float) { NORMAL(1.0f), LARGE(1.15f), EXTRA_LARGE(1.3f) }
    val DEFAULT_TEXT_SIZE = TextSize.LARGE
    fun textSizeFromName(name: String?): TextSize =
        TextSize.entries.firstOrNull { it.name == name } ?: DEFAULT_TEXT_SIZE

    /** Respect the system animator scale (reduced-motion / battery savers). */
    fun animationsEnabled(animatorDurationScale: Float): Boolean =
        animatorDurationScale > 0f

    /** WCAG contrast ratio between two sRGB colours, for AA checks in tests. */
    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(value: Float): Double {
            val v = value.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}

@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        UiSkinLogic.animationsEnabled(scale)
    }
}

/**
 * Emoji in a soft circle with a short, bounded pulse (3 beats, then still).
 * Finite on purpose: no endless motion for elderly users, no battery drain,
 * no never-idle UI tests. Decorative: hidden from TalkBack, words carry meaning.
 */
@Composable
fun AnimatedEmojiBadge(
    emoji: String,
    modifier: Modifier = Modifier,
    badgeSize: Int = 64,
    background: Color = MaterialTheme.colorScheme.secondaryContainer,
    swing: Boolean = false
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val scale = remember { Animatable(1f) }
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(emoji, animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        repeat(3) {
            if (swing) {
                rotation.animateTo(14f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
                rotation.animateTo(-14f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
                rotation.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
            } else {
                scale.animateTo(1.14f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
                scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }
    Box(
        modifier = modifier
            .size(badgeSize.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .clearAndSetSemantics { }
            .testTag("animated_emoji_badge"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji,
            fontSize = UiSkinLogic.emojiFontSizeSp(badgeSize, LocalDensity.current.fontScale).sp,
            modifier = Modifier
                .scale(scale.value)
                .rotate(rotation.value)
        )
    }
}


/**
 * Real UrgentCall logo (launcher icon, no new asset/size) with the same
 * finite 3-beat pulse. Replaces every shield emoji/image (user
 * 2026-12-31). Decorative: word label always shown beside it.
 */
@Composable
fun AnimatedLogoBadge(
    modifier: Modifier = Modifier,
    badgeSize: Int = 88,
    background: Color = Color.White
) {
    val animationsEnabled = rememberAnimationsEnabled()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) return@LaunchedEffect
        repeat(3) {
            scale.animateTo(1.1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
            scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    Box(
        modifier = modifier
            .size(badgeSize.dp)
            .clip(CircleShape)
            .background(background)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .clearAndSetSemantics { }
            .testTag("app_logo_badge"),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size((badgeSize * 0.92f).dp)
                .clip(CircleShape)
                .scale(scale.value)
        )
    }
}

/**
 * Brand card: white fill, 2dp teal border, soft shadow. The border
 * (not the fill) separates card from the teal-wash page for elderly
 * eyes; fill-vs-page alone measured only ~1.3:1.
 */
@Composable
fun EngagingCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(UiSkinLogic.CARD_BORDER_DP.dp, borderColor),
        elevation = CardDefaults.cardElevation(
            defaultElevation = UiSkinLogic.CARD_ELEVATION_DP.dp
        )
    ) { content() }
}

/**
 * 1-2-3 story strip, concept board1: three numbered WHITE tiles
 * (1 Silent, 2 missed calls, 3 RINGS LOUD); the live/highlighted tile
 * turns pale peach with an orange border. Intro highlight walks the
 * steps once, then rests; real call progress takes over. The numeral
 * badge is decorative for TalkBack — emoji + plain word carry meaning.
 */
@Composable
fun HowItWorksStrip(
    requiredCount: Int,
    activeCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val animationsEnabled = rememberAnimationsEnabled()
    var introFrame by remember { mutableIntStateOf(0) }
    LaunchedEffect(animationsEnabled) {
        if (!animationsEnabled) {
            introFrame = 2
            return@LaunchedEffect
        }
        for (frame in 1..2) {
            delay(800)
            introFrame = frame
        }
    }
    val highlight = UiSkinLogic.howHighlight(activeCount, requiredCount, introFrame)
    val steps = listOf(
        "🔇" to stringResource(R.string.how_silent),
        "📞" to stringResource(R.string.how_missed_calls, requiredCount),
        "🔔" to stringResource(R.string.how_rings_loud)
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("how_it_works_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { index, (emoji, label) ->
            val isHighlighted = index == highlight
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .shadow(3.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        // v4 tint progression cyan -> light peach -> peach;
                        // dark label stays >=7:1 on every tint.
                        when {
                            isHighlighted -> MaterialTheme.colorScheme.primaryContainer
                            index == 0 -> MaterialTheme.colorScheme.secondaryContainer
                            index == 1 -> Color(0xFFFFF0DD)
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
                    )
                    .border(
                        width = if (isHighlighted) {
                            UiSkinLogic.TILE_HIGHLIGHT_BORDER_DP.dp
                        } else {
                            UiSkinLogic.TILE_BORDER_DP.dp
                        },
                        color = if (isHighlighted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 4.dp, vertical = 10.dp)
                    .testTag("how_step_$index")
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (index == 2) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                        )
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${index + 1}",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (14f / LocalDensity.current.fontScale.coerceAtLeast(0.85f)).sp
                    )
                }
                Text(
                    text = emoji,
                    fontSize = ((if (isHighlighted) 36f else 30f) / LocalDensity.current.fontScale.coerceAtLeast(0.85f)).sp,
                    modifier = Modifier.clearAndSetSemantics { }
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** UI-only text-size preference (SharedPreferences; core/settings untouched). */
object TextSizePreference {
    private const val PREFS = "ui_prefs"
    private const val KEY = "text_size"
    fun load(context: Context): UiSkinLogic.TextSize =
        UiSkinLogic.textSizeFromName(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    fun save(context: Context, size: UiSkinLogic.TextSize) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, size.name).apply()
    }
}
