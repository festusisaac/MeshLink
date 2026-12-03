package app.meshlink.model

import kotlinx.serialization.Serializable

/** This device's persistent mesh identity. */
@Serializable
data class Identity(
    val nodeId: String,
    val name: String,
)
