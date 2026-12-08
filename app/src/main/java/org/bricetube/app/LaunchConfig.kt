package org.bricetube.app

/**
 * Settings handed to the app when it is started from adb, so nothing has to be typed on the TV:
 *
 *   adb shell am start -n <package>/org.bricetube.app.MainActivity \
 *       --es server http://192.168.1.20:8080 --es user admin --es password 'secret'
 *
 * Kept free of Android classes so it can be unit-tested.
 */
object LaunchConfig {
    data class Settings(val server: String, val user: String, val password: String)

    /**
     * Returns the settings to use after applying the launch extras, or null when there is nothing to apply.
     *
     * A server without a scheme is taken as http://. If the server address changes and no password is given,
     * the saved user name and password are cleared, so credentials saved for one server are never sent to another.
     */
    fun merge(current: Settings, server: String?, user: String?, password: String?): Settings? {
        val newServer = server?.trim()?.trimEnd('/')?.let { s ->
            when {
                s.isEmpty() -> null
                s.startsWith("http://", true) || s.startsWith("https://", true) -> s
                "://" in s -> null // some other scheme: ignore it
                else -> "http://$s"
            }
        }
        val newUser = user?.trim()
        if (newServer == null && newUser == null && password == null) return null

        val serverValue = newServer ?: current.server
        val changed = serverValue != current.server
        return Settings(
            server = serverValue,
            user = newUser ?: if (changed) "" else current.user,
            password = password ?: if (changed) "" else current.password,
        )
    }
}
