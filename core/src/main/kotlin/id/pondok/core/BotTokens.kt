package id.pondok.core

object BotTokens {
    private const val TELEGRAM = "/root/bots/telegram"
    private val ownToken = Regex("""(?m)^\s*(?:export\s+)?BOT_TOKEN\s*=""")

    fun usesSavedTelegramToken(directory: String, id: Long, tgProfileId: Long, environment: String, envFile: String): Boolean {
        if (directory == TELEGRAM) return true
        if (id == 0L || id != tgProfileId || !directory.startsWith("/root/scripts/")) return false
        return !ownToken.containsMatchIn(environment) && !ownToken.containsMatchIn(envFile)
    }
}
