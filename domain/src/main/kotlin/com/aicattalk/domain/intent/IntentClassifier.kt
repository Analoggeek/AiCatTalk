package com.aicattalk.domain.intent

import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject

/**
 * Deterministic, fully offline intent classifier for Hindi, English and Hinglish.
 *
 * Why rules first and not an LLM? Intent for a small, closed set of household
 * phrases is a solved problem; a transparent keyword/score model is instant,
 * works offline, is testable, and never hallucinates. When cloud AI is
 * configured, [com.aicattalk.data.ai.CloudIntentRefiner] can *raise* confidence
 * and pick up CUSTOM sentences, but the offline result is always available.
 *
 * Scoring: every keyword hit adds its weight; language-specific keywords are
 * weighted slightly higher when the detected language matches, so Hinglish
 * input is understood even when the words are Romanised Hindi.
 */
class IntentClassifier @Inject constructor() {

    data class Keyword(val text: String, val weight: Float, val languages: Set<SupportedLanguage> = SupportedLanguage.entries.toSet())

    data class Rule(val intent: HumanIntent, val keywords: List<Keyword>)

    private val rules: List<Rule> = buildList {
        add(Rule(HumanIntent.GOOD_MORNING, listOf(
            kw("good morning", 3f), kw("morning", 1.2f), kw("subah", 2.5f), kw("सुबह", 2.5f), kw("सुप्रभात", 3f),
            kw("suprabhat", 3f), kw("buenos días", 3f), kw("bonjour", 2.5f), kw("guten morgen", 3f),
            kw("おはよう", 3f), kw("早上好", 3f), kw("صباح الخير", 3f)
        )))
        add(Rule(HumanIntent.GOOD_NIGHT, listOf(
            kw("good night", 3f), kw("goodnight", 3f), kw("night night", 2.5f), kw("sleep well", 2.2f),
            kw("raat", 2.2f), kw("रात", 2.2f), kw("shubh ratri", 3f), kw("सो जाओ", 2.2f), kw("so jao", 2.2f),
            kw("buenas noches", 3f), kw("bonne nuit", 3f), kw("gute nacht", 3f), kw("おやすみ", 3f),
            kw("晚安", 3f), kw("تصبح على خير", 3f)
        )))
        add(Rule(HumanIntent.FOOD, listOf(
            kw("hungry", 3f), kw("food", 2.4f), kw("eat", 2.2f), kw("dinner", 2.2f), kw("breakfast", 2.2f),
            kw("lunch", 2.2f), kw("treat", 2f), kw("snack", 2f), kw("kibble", 2.2f), kw("wet food", 2.6f),
            kw("khana", 2.6f), kw("खाना", 2.6f), kw("bhookh", 3f), kw("भूख", 3f), kw("rotto", 2f), kw("दूध", 1.6f),
            kw("comer", 2.4f), kw("hambre", 3f), kw("manger", 2.4f), kw("faim", 3f), kw("essen", 2.4f), kw("hunger", 3f),
            kw("ごはん", 2.6f), kw("食べ", 2.4f), kw("吃", 2.4f), kw("طعام", 2.4f), kw("جوع", 3f)
        )))
        add(Rule(HumanIntent.WATER, listOf(
            kw("water", 3f), kw("drink", 2.4f), kw("thirsty", 3f), kw("bowl", 2f),
            kw("paani", 2.8f), kw("पानी", 2.8f), kw("piyo", 1.8f), kw("agua", 2.8f), kw("wasser", 2.8f),
            kw("eau", 2.6f), kw("水", 2.6f), kw("ماء", 2.8f)
        )))
        add(Rule(HumanIntent.PLAY, listOf(
            kw("play", 3f), kw("game", 2f), kw("toy", 2.4f), kw("ball", 2f), kw("catch", 1.8f), kw("chase", 2f),
            kw("khel", 2.8f), kw("खेल", 2.8f), kw("khelna", 2.8f), kw("jugar", 2.8f), kw("jeu", 2.6f), kw("spielen", 2.8f),
            kw("遊", 2.6f), kw("玩", 2.6f), kw("لعب", 2.6f)
        )))
        add(Rule(HumanIntent.COME_HERE, listOf(
            kw("come here", 3f), kw("come", 2.2f), kw("c'mere", 2.8f), kw("here kitty", 3f), kw("come to me", 2.8f),
            kw("aaja", 2.8f), kw("aa jao", 2.8f), kw("आजा", 2.8f), kw("आ जाओ", 2.8f), kw("idhar aao", 2.8f),
            kw("वें", 2f), kw("ven aquí", 3f), kw("viens", 2.6f), kw("komm her", 2.8f), kw("おいで", 2.8f),
            kw("过来", 2.8f), kw("تعال", 2.8f)
        )))
        add(Rule(HumanIntent.STOP, listOf(
            kw("stop", 3f), kw("no", 1.6f), kw("don't", 2.2f), kw("dont", 2.2f), kw("quit", 2.2f), kw("enough", 2f),
            kw("chhodo", 2.6f), kw("छोड़ो", 2.6f), kw("ruk", 2.6f), kw("रुको", 2.6f), kw("bas", 2f), kw("बस", 1.8f),
            kw("basta", 2.6f), kw("arrête", 2.8f), kw("stopp", 2.6f), kw("やめ", 2.6f), kw("停", 2.6f), kw("توقف", 2.8f)
        )))
        add(Rule(HumanIntent.AFFECTION, listOf(
            kw("love you", 3f), kw("i love", 2.8f), kw("sweet", 1.8f), kw("cute", 1.8f), kw("kiss", 2f), kw("hug", 2f),
            kw("good boy", 2.8f), kw("good girl", 2.8f), kw("baby", 1.6f), kw("darling", 1.8f), kw("my cat", 1.8f),
            kw("pyaar", 2.8f), kw("प्यार", 2.8f), kw("jaan", 2.2f), kw("जान", 2f), kw("mera bacha", 2.6f),
            kw("te amo", 3f), kw("je t'aime", 3f), kw("ich liebe", 3f), kw("愛して", 3f), kw("爱你", 3f), kw("أحبك", 3f)
        )))
        add(Rule(HumanIntent.GREETING, listOf(
            kw("hello", 3f), kw("hi", 2.6f), kw("hey", 2.4f), kw("namaste", 3f), kw("नमस्ते", 3f), kw("namaskar", 2.8f),
            kw("kaise ho", 2.6f), kw("कैसे हो", 2.6f), kw("hola", 3f), kw("salut", 2.8f), kw("hallo", 2.8f),
            kw("こんにちは", 3f), kw("你好", 3f), kw("مرحبا", 3f), kw("good evening", 2.8f), kw("good afternoon", 2.8f)
        )))
        add(Rule(HumanIntent.COMFORT, listOf(
            kw("it's ok", 2.6f), kw("its ok", 2.6f), kw("don't worry", 2.8f), kw("dont worry", 2.8f), kw("comfort", 2.4f),
            kw("shh", 2.4f), kw("there there", 2.6f), kw("relax", 2.4f), kw("calm", 2.4f), kw("poor thing", 2.6f),
            kw("koi baat nahi", 2.6f), kw("कोई बात नहीं", 2.6f), kw("ghabrao mat", 2.8f), kw("tranquilo", 2.6f),
            kw("du calme", 2.6f), kw("ganz ruhig", 2.6f), kw("大丈夫", 2.6f), kw("没事", 2.6f), kw("لا تقلق", 2.8f)
        )))
        add(Rule(HumanIntent.REASSURANCE, listOf(
            kw("i'm here", 2.8f), kw("im here", 2.8f), kw("you're safe", 2.8f), kw("you are safe", 2.8f),
            kw("mein hoon na", 2.8f), kw("main hoon na", 2.8f), kw("मैं हूँ ना", 2.8f), kw("main hoon", 2.4f),
            kw("estoy aquí", 2.8f), kw("je suis là", 2.8f), kw("ich bin da", 2.8f), kw("大丈夫だよ", 2.8f),
            kw("我在这里", 2.8f), kw("أنا هنا", 2.8f)
        )))
        add(Rule(HumanIntent.SLEEPING, listOf(
            kw("sleep", 3f), kw("nap", 2.4f), kw("bed", 2.2f), kw("tired", 2.2f), kw("go to sleep", 3f),
            kw("so jao", 2.6f), kw("सो", 2.4f), kw("neend", 2.4f), kw("नींद", 2.4f), kw("dormir", 2.8f),
            kw("schlafen", 2.8f), kw("寝", 2.6f), kw("睡", 2.6f), kw("نوم", 2.8f), kw("نام", 2.8f)
        )))
        add(Rule(HumanIntent.ATTENTION, listOf(
            kw("look at me", 2.8f), kw("hey you", 2.4f), kw("excuse me", 2.2f), kw("listen", 2.2f), kw("oi", 2f),
            kw("suno", 2.6f), kw("सुनो", 2.6f), kw("idhar dekho", 2.6f), kw("oye", 2.2f), kw("ओए", 2.2f),
            kw("oye", 2.2f), kw("escucha", 2.6f), kw("écoute", 2.6f), kw("hör mal", 2.6f), kw("聞いて", 2.6f)
        )))
    }

    private fun kw(text: String, weight: Float, languages: Set<SupportedLanguage> = SupportedLanguage.entries.toSet()) =
        Keyword(text, weight, languages)

    fun classify(rawText: String, language: SupportedLanguage = SupportedLanguage.ENGLISH): IntentResult {
        val text = normalize(rawText)
        if (text.isBlank()) return IntentResult(HumanIntent.CUSTOM, 0f, "empty input")

        val best = rules
            .map { rule -> rule.intent to score(rule, text, language) }
            .maxByOrNull { it.second }

        if (best == null || best.second <= 0f) {
            return IntentResult(HumanIntent.CUSTOM, 0.4f, "No keyword matched — treated as a free-form sentence")
        }

        // Saturating score -> confidence, so a single hit is never 100%.
        val confidence = (1f - kotlin.math.exp(-best.second / 2.2f)).coerceIn(0.35f, 0.97f)
        return IntentResult(
            intent = best.first,
            confidence = confidence,
            reason = "Matched ${best.first.displayName.lowercase()} cues (score ${String.format(Locale.US, "%.1f", best.second)})"
        )
    }

    private fun score(rule: Rule, normalizedText: String, language: SupportedLanguage): Float =
        // sumOf only has Int and Double accumulators; a Float lambda is ambiguous.
        // Sum in Double and narrow once, which is also what we want numerically.
        rule.keywords.sumOf { keyword ->
            if (!normalizedText.contains(keyword.text)) 0.0
            else {
                val langBoost = if (language in keyword.languages) 1.0f else 0.85f
                // Longer phrases are more specific, and CJK/Arabic words are tokenized
                // differently so use character length as a mild tiebreaker.
                val specificity = 1f + (keyword.text.length.coerceAtMost(14) / 40f)
                (keyword.weight * langBoost * specificity).toDouble()
            }
        }.toFloat()

    /** Lowercase, strip diacritics and punctuation. Devanagari / CJK pass through. */
    private fun normalize(input: String): String {
        val lowered = input.lowercase(Locale.ROOT)
        val stripped = Normalizer.normalize(lowered, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return stripped.replace(Regex("[\\p{Punct}&&[^'\\u0900-\\u097F\\u3040-\\u30FF\\u4E00-\\u9FFF\\u0600-\\u06FF]]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    data class IntentResult(val intent: HumanIntent, val confidence: Float, val reason: String)
}
