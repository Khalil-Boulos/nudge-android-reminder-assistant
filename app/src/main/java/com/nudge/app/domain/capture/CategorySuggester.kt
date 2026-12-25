package com.nudge.app.domain.capture

import com.nudge.app.domain.model.Category

/**
 * Guesses a category from a task's wording. It starts from a small built-in vocabulary and learns from
 * how the user has filed earlier tasks, entirely on the device.
 */
class CategorySuggester(
    private val categories: List<Category>,
    history: List<FiledTitle> = emptyList(),
) {
    data class FiledTitle(val title: String, val categoryId: Long)

    /** word -> category id -> how many earlier tasks used it there. */
    private val learned: Map<String, Map<Long, Int>> = history
        .flatMap { filed -> words(filed.title).toSet().map { it to filed.categoryId } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, ids) -> ids.groupingBy { it }.eachCount() }

    fun suggest(title: String): Category? {
        val words = words(title)
        if (words.isEmpty()) return null
        val scores = categories.associateWith { category ->
            words.sumOf { word -> learnedScore(word, category) + vocabularyScore(word, category) }
        }
        val ranked = scores.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        val runnerUp = ranked.getOrNull(1)?.value ?: 0.0
        // Only speak up when there is evidence and it clearly favours one category.
        return best.key.takeIf { best.value >= 1.0 && best.value > runnerUp * 1.25 }
    }

    /** Seen at least twice, and mostly in this category. */
    private fun learnedScore(word: String, category: Category): Double {
        val counts = learned[word] ?: return 0.0
        val here = counts[category.id] ?: return 0.0
        val total = counts.values.sum()
        if (total < 2) return 0.0
        return 2.0 * here / total
    }

    private fun vocabularyScore(word: String, category: Category): Double {
        val vocabulary = VOCABULARY[category.name.lowercase()] ?: return 0.0
        return if (word in vocabulary || word.removeSuffix("s") in vocabulary) 1.0 else 0.0
    }

    companion object {
        private val STOP_WORDS = setOf(
            "the", "and", "for", "with", "from", "about", "into", "that", "this", "your", "our", "his", "her",
            "their", "some", "get", "make", "take", "new", "check", "finish", "start", "prepare", "send",
        )

        fun words(text: String): List<String> =
            text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 && it !in STOP_WORDS }

        private fun vocabulary(words: String) = words.trim().split(Regex("\\s+")).toSet()

        private val VOCABULARY: Map<String, Set<String>> = mapOf(
            "school" to vocabulary(
                """study homework assignment exam quiz test essay thesis lecture lab class tutor tutorial revise
                revision university college school campus semester professor teacher coursework textbook chapter
                math maths algebra calculus physics chemistry biology history literature scholarship tuition
                dissertation seminar flashcard admission course""",
            ),
            "work" to vocabulary(
                """meeting report client boss manager invoice proposal presentation standup deadline deploy
                payroll timesheet colleague interview office email slides quarterly budget contract stakeholder
                sprint project resume linkedin payslip onboarding memo agenda""",
            ),
            "health" to vocabulary(
                """doctor dentist gym workout exercise medicine medication pill tablet vitamin antibiotic run
                running jog yoga stretch meditate meditation therapy therapist physio prescription pharmacy
                checkup water sleep walk swim weigh blood vaccine appointment optician dermatologist insulin
                inhaler hydrate""",
            ),
            "personal" to vocabulary(
                """mom mum mother dad father grandma grandpa sister brother wife husband birthday anniversary
                bill bills rent groceries grocery laundry dishes trash bins clean vacuum cook dinner bank
                passport insurance internet electricity haircut plants dog cat vet car parcel gift present
                friend party holiday vacation flight hotel buy call""",
            ),
        )
    }
}
