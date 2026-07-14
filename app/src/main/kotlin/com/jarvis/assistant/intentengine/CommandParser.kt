package com.jarvis.assistant.intentengine

/**
 * Local, offline command router.
 *
 * This is intentionally simple (RegEx over the raw utterance) so commands work instantly,
 * with zero network round-trip, for the fixed vocabulary we support today. Anything that
 * doesn't match a known pattern falls through to [Command.NeedsDeepReasoning], which is the
 * seam where a Gemini Flash / Claude call (see [com.jarvis.assistant.network.LlmApiClient])
 * can later take over for open-ended "figure out the UI and do X" requests.
 */
object CommandParser {

    private val OPEN_APP = Regex("""^\s*open\s+(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val CLICK_ELEMENT = Regex("""^\s*(?:click|tap on|press)\s+(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val TAP_COORDS = Regex("""^\s*tap\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s*$""", RegexOption.IGNORE_CASE)
    private val GO_BACK = Regex("""^\s*go\s*back\s*$""", RegexOption.IGNORE_CASE)
    private val GO_HOME = Regex("""^\s*go\s*home\s*$""", RegexOption.IGNORE_CASE)

    fun parse(rawText: String): Command {
        val text = rawText.trim()
        if (text.isBlank()) return Command.Unknown(rawText)

        // Order matters: "tap <x> <y>" must be checked before the generic
        // click/tap-on/press pattern, since both start with "tap".
        TAP_COORDS.find(text)?.let { match ->
            val x = match.groupValues[1].toFloatOrNull()
            val y = match.groupValues[2].toFloatOrNull()
            if (x != null && y != null) return Command.TapCoordinates(x, y)
        }

        if (GO_BACK.matches(text)) return Command.GoBack
        if (GO_HOME.matches(text)) return Command.GoHome

        OPEN_APP.find(text)?.let { match ->
            val appName = match.groupValues[1].trim()
            if (appName.isNotEmpty()) return Command.OpenApp(appName)
        }

        CLICK_ELEMENT.find(text)?.let { match ->
            val label = match.groupValues[1].trim()
            if (label.isNotEmpty()) return Command.ClickElement(label)
        }

        // Nothing local matched — hand off to the (future) LLM reasoning path.
        return Command.NeedsDeepReasoning(text)
    }
}
