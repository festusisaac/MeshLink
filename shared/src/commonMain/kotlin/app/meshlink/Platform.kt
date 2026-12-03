package app.meshlink

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
