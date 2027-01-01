package ru.tamada.app.domain

/** The same round in every language of the app, with everything needed to judge it without any AI. */
data class PolyglotText(
    val prompts: Map<PartyLanguage, String>,
    /** The first variant of each language is the one that is read aloud. */
    val answers: Map<PartyLanguage, List<String>>,
    val rule: AnswerRule = AnswerRule.Named(),
    /** What the screen shows when the prompt itself is only for the ears. */
    val shown: Map<PartyLanguage, String>? = null
) {
    val allAnswers: List<String> by lazy { answers.values.flatten().distinct() }

    /** For «Верю — не верю»: whether the statement is true. */
    val isTrue: Boolean? get() = (rule as? AnswerRule.Belief)?.isTrue
}

/** How a spoken answer is turned into a verdict. */
sealed interface AnswerRule {
    /**
     * Any of the answers.
     * @param decoys the wrong options; naming several of them as well means reading out the whole list
     * @param isAlikeEverywhere whether an answer in any language means the same: a proverb ends in its own way in each
     * @param theme what the answer is about, if that is a theme of the word bank
     */
    data class Named(
        val decoys: Map<PartyLanguage, List<String>> = emptyMap(),
        val isAlikeEverywhere: Boolean = true,
        val theme: WordTheme? = null
    ) : AnswerRule

    data class Belief(val isTrue: Boolean) : AnswerRule

    data class Number(val value: Int) : AnswerRule

    /** All the words in the given order. */
    data class InOrder(val words: Map<PartyLanguage, List<String>>) : AnswerRule

    /** A tongue twister said after the host. */
    data class Repeat(val phrases: Map<PartyLanguage, String>) : AnswerRule

    /** At least [goal] different things of the theme within [seconds]. */
    data class ManyOf(val theme: WordTheme, val goal: Int, val seconds: Int) : AnswerRule

    /** The people at the table see who has won. */
    data object ByTable : AnswerRule
}
