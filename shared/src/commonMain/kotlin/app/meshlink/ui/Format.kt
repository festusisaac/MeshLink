package app.meshlink.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.meshlink.model.MeshMessage
import app.meshlink.util.epochMillis
import app.meshlink.util.formatShortDate
import app.meshlink.util.localDayNumber
import kotlinx.coroutines.delay

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val TICK_MS = 30_000L

/** Wall-clock time that updates every 30 seconds, for "5 min ago" labels. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(epochMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TICK_MS)
            now = epochMillis()
        }
    }
    return now
}

/** "Just now", "12 min ago", "3 h ago", "Yesterday" or a short date. */
fun relativeTime(thenMs: Long, nowMs: Long): String {
    val age = (nowMs - thenMs).coerceAtLeast(0)
    val days = localDayNumber(nowMs) - localDayNumber(thenMs)
    return when {
        age < MINUTE_MS -> "Just now"
        age < HOUR_MS -> "${age / MINUTE_MS} min ago"
        days == 0L -> "${age / HOUR_MS} h ago"
        days == 1L -> "Yesterday"
        else -> formatShortDate(thenMs)
    }
}

/** "Today", "Yesterday" or a short date, for chat day separators. */
fun dayLabel(thenMs: Long, nowMs: Long): String = when (localDayNumber(nowMs) - localDayNumber(thenMs)) {
    0L -> "Today"
    1L -> "Yesterday"
    else -> formatShortDate(thenMs)
}

/** Whole minutes since [sinceMs], e.g. "14 min" or "2 h 5 min". */
fun durationSince(sinceMs: Long, nowMs: Long): String {
    val minutes = ((nowMs - sinceMs).coerceAtLeast(0)) / MINUTE_MS
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

/**
 * Radio hops the received copy took to get here. The path holds the sender and every relay but
 * not this device, so its size is the hop count.
 */
val MeshMessage.hops: Int get() = path.size

/** Relays between the sender and this device, e.g. "Ada → Tunde", or `null` if it came direct. */
val MeshMessage.relays: String? get() = path.drop(1).takeIf { it.isNotEmpty() }?.joinToString(" → ")

/** Route line for alert cards: "via Ada → Tunde · 3 hops" or "direct · 1 hop". */
fun MeshMessage.routeText(): String {
    val hopText = if (hops == 1) "1 hop" else "$hops hops"
    return relays?.let { "via $it · $hopText" } ?: "direct · $hopText"
}

/** "phone" or "phones". */
fun phones(count: Int): String = if (count == 1) "1 phone" else "$count phones"

/** What a phone did on an alert's route. */
enum class RouteRole { Sender, Relay, You }

/** One phone on an alert's route, for the "How it reached you" view. */
data class RouteStop(val name: String, val role: RouteRole)

/**
 * The phones a received message passed through: the sender, every relay in order, then this
 * phone. A message this phone sent has only itself on the route.
 */
fun MeshMessage.routeStops(mine: Boolean): List<RouteStop> = buildList {
    add(RouteStop(if (mine) "You" else senderName, RouteRole.Sender))
    if (!mine) {
        path.drop(1).forEach { add(RouteStop(it, RouteRole.Relay)) }
        add(RouteStop("You", RouteRole.You))
    }
}

/**
 * Further hops the message may still travel from this phone. A received copy is forwarded with
 * `ttl - 1`; a message this phone sent goes out with its full `ttl`.
 */
fun MeshMessage.hopsLeft(mine: Boolean): Int = (if (mine) ttl else ttl - 1).coerceAtLeast(0)
