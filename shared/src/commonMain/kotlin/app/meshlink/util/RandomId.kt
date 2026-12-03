package app.meshlink.util

import kotlin.random.Random

private const val DEFAULT_ID_BYTES = 16
private const val HEX_RADIX = 16
private const val BYTE_VALUES = 256

/** Returns a random lowercase hex ID of [byteCount] bytes (32 characters by default). */
fun randomId(random: Random = Random.Default, byteCount: Int = DEFAULT_ID_BYTES): String =
    buildString(byteCount * 2) {
        repeat(byteCount) {
            append(random.nextInt(BYTE_VALUES).toString(HEX_RADIX).padStart(2, '0'))
        }
    }
