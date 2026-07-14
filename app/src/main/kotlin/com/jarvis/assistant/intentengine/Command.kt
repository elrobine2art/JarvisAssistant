package com.jarvis.assistant.intentengine

/**
 * A structured, executable representation of a parsed voice utterance.
 *
 * [CommandParser] turns raw speech text into one of these; [CommandExecutor] turns one of
 * these into an actual system action. Keeping the two separate is what lets us swap the
 * local regex parser out for an LLM-based one later without touching execution at all.
 */
sealed class Command {
    /** "open settings", "open chrome" */
    data class OpenApp(val appName: String) : Command()

    /** "click continue", "click system" */
    data class ClickElement(val label: String) : Command()

    /** "tap 500 900" — raw screen-coordinate tap */
    data class TapCoordinates(val x: Float, val y: Float) : Command()

    /** Go back / go home — small quality-of-life extras beyond the three required verbs. */
    object GoBack : Command()
    object GoHome : Command()

    /** Didn't match any local pattern — the slot where a future LLM call plugs in. */
    data class NeedsDeepReasoning(val rawText: String) : Command()

    /** Matched nothing and no LLM fallback was configured/available. */
    data class Unknown(val rawText: String) : Command()
}
