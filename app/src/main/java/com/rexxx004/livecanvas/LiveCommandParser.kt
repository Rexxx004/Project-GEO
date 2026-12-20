package com.geozen.live

/**
 * Converts viewer chat text into GEOZEN control commands.
 *
 * This parser is deliberately transport-agnostic: a TikTok LIVE event adapter
 * supplies the comment text, and the Live Monitor decides whether the sender
 * is allowed to run host/moderator commands.
 */
sealed interface LiveChatCommand {
    data class SongRequest(val query: String) : LiveChatCommand
    data object Skip : LiveChatCommand
    data object Pause : LiveChatCommand
    data object Resume : LiveChatCommand
    data object ShowQueue : LiveChatCommand
    data object NowPlaying : LiveChatCommand
    data object ClearQueue : LiveChatCommand
    data object Help : LiveChatCommand
}

object LiveCommandParser {
    private const val MAX_REQUEST_LENGTH = 160

    /**
     * Returns null for ordinary chat or malformed commands.
     * Supported commands: !req/!request/!play <song>, !skip/!next,
     * !pause, !resume, !play (resume), !queue, !np, !clear, and !help.
     */
    fun parse(message: String, prefix: String = "!"): LiveChatCommand? {
        val cleanPrefix = prefix.trim().takeIf { it.isNotEmpty() } ?: return null
        val text = message.trim()
        if (!text.startsWith(cleanPrefix)) return null

        val commandLine = text.removePrefix(cleanPrefix).trim()
        if (commandLine.isEmpty()) return null

        val command = commandLine.substringBefore(' ').lowercase()
        val argument = commandLine.substringAfter(' ', "").trim()

        return when (command) {
            "req", "request", "song" -> {
                val query = argument.take(MAX_REQUEST_LENGTH).trim()
                query.takeIf { it.isNotEmpty() }?.let { LiveChatCommand.SongRequest(it) }
            }
            "skip", "next" -> LiveChatCommand.Skip.takeIf { argument.isEmpty() }
            "play" -> if (argument.isEmpty()) LiveChatCommand.Resume else {
                val query = argument.take(MAX_REQUEST_LENGTH).trim()
                query.takeIf { it.isNotEmpty() }?.let { LiveChatCommand.SongRequest(it) }
            }
            "pause" -> LiveChatCommand.Pause.takeIf { argument.isEmpty() }
            "resume" -> LiveChatCommand.Resume.takeIf { argument.isEmpty() }
            "queue" -> LiveChatCommand.ShowQueue.takeIf { argument.isEmpty() }
            "np" -> LiveChatCommand.NowPlaying.takeIf { argument.isEmpty() }
            "clear" -> LiveChatCommand.ClearQueue.takeIf { argument.isEmpty() }
            "help" -> LiveChatCommand.Help.takeIf { argument.isEmpty() }
            else -> null
        }
    }
}
