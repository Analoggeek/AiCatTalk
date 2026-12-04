package com.aicattalk.domain.intent

import com.aicattalk.core.model.CatIntentPlan
import com.aicattalk.core.model.CatVocalization
import com.aicattalk.core.model.HumanIntent
import com.aicattalk.core.model.SupportedLanguage
import javax.inject.Inject

/**
 * Maps a recognised human intent to an ordered cat-vocalisation response.
 *
 * The mapping is explicit and data-driven so behaviour is reviewable and
 * testable. Pitch shifts stay inside 0.85–1.12× where feline timbre survives;
 * every plan uses at least one clip and responses are rotated by the sound
 * engine, so the same intent never replays the identical file twice in a row.
 */
class CatResponsePlanner @Inject constructor() {

    data class ResponseRecipe(
        val vocalizations: List<CatVocalization>,
        val pitchFactor: Float,
        val gainDb: Float,
        val texts: Map<SupportedLanguage, String>,
        val reason: String
    )

    private fun text(en: String, hi: String, es: String, fr: String, de: String, ja: String, zh: String, ar: String) =
        mapOf(
            SupportedLanguage.ENGLISH to en,
            SupportedLanguage.HINDI to hi,
            SupportedLanguage.HINGLISH to hi,
            SupportedLanguage.SPANISH to es,
            SupportedLanguage.FRENCH to fr,
            SupportedLanguage.GERMAN to de,
            SupportedLanguage.JAPANESE to ja,
            SupportedLanguage.CHINESE to zh,
            SupportedLanguage.ARABIC to ar
        )

    private val recipes: Map<HumanIntent, ResponseRecipe> = mapOf(
        HumanIntent.GREETING to ResponseRecipe(
            listOf(CatVocalization.FRIENDLY_GREETING, CatVocalization.SOFT_PURR), 1.02f, 0f,
            text("Mrrp! Hello — I heard you.", "म्याऊँ! नमस्ते, मैंने सुना।", "¡Miau! Hola, te escuché.",
                "Mrr ! Bonjour, je t'ai entendu.", "Miau! Hallo, ich habe dich gehört.",
                "ミャウ！こんにちは、聞こえたよ。", "喵！你好，我听见了。", "مياو! مرحبًا، سمعتك."),
            "Greeting → warm greeting meow with a soft purr tail"
        ),
        HumanIntent.AFFECTION to ResponseRecipe(
            listOf(CatVocalization.SOFT_PURR, CatVocalization.SHORT_MEOW), 0.98f, -1f,
            text("Prrrr… I like you too.", "पुर्र… मुझे भी तुम पसंद हो।", "Prrrr… yo también te quiero.",
                "Prrrr… moi aussi je t'aime bien.", "Prrrr… ich mag dich auch.",
                "ゴロゴロ… ぼくも好きだよ。", "呼噜噜…我也喜欢你。", "خرخر… أنا أحبك أيضًا."),
            "Affection → purr-first response, the most reliable comfort signal"
        ),
        HumanIntent.FOOD to ResponseRecipe(
            listOf(CatVocalization.SOFT_ATTENTION, CatVocalization.SHORT_MEOW), 1.06f, 0f,
            text("Mrrow? …did someone say food?", "म्याऊँ? …खाने की बात हुई क्या?", "¿Miau? …¿alguien dijo comida?",
                "Miaou ? …quelqu'un a parlé de nourriture ?", "Miau? …hat jemand Futter gesagt?",
                "ミャオ？…ごはんの話？", "喵？…是说到吃的了吗？", "مياو؟ …هل قال أحد طعام؟"),
            "Food → insistent short meow with an attention call"
        ),
        HumanIntent.WATER to ResponseRecipe(
            listOf(CatVocalization.SHORT_MEOW, CatVocalization.SOFT_PURR), 1.04f, -1f,
            text("Mrp! Water sounds good.", "म्याऊँ! पानी अच्छा लगेगा।", "¡Mrp! El agua suena bien.",
                "Mrp ! De l'eau, volontiers.", "Mrp! Wasser klingt gut.",
                "ミャ！水いいね。", "喵！喝水不错。", "مياو! الماء فكرة جيدة."),
            "Water → short call followed by a contented purr"
        ),
        HumanIntent.PLAY to ResponseRecipe(
            listOf(CatVocalization.EXCITED_CHIRP, CatVocalization.PLAYFUL_MEOW), 1.1f, 1f,
            text("Prrt-chirp! Let's go!", "प्रर्र्ट! चलो खेलें!", "¡Prrt! ¡Vamos a jugar!",
                "Prrt ! On joue ?", "Prrt! Los, spielen wir!",
                "プルルッ！遊ぼう！", "啾！我们来玩吧！", "بررت! هيا نلعب!"),
            "Play → high-arousal chirp before a playful meow"
        ),
        HumanIntent.ATTENTION to ResponseRecipe(
            listOf(CatVocalization.LONG_MEOW), 1.03f, 0f,
            text("Meeeow? I'm right here.", "म्याऊँ? मैं यहीं हूँ।", "¿Miaaau? Estoy aquí.",
                "Miaaou ? Je suis là.", "Miaaau? Ich bin hier.",
                "ミャーオ？ここにいるよ。", "喵——？我在这儿。", "مياااو؟ أنا هنا."),
            "Attention → drawn-out meow that carries across a room"
        ),
        HumanIntent.COMFORT to ResponseRecipe(
            listOf(CatVocalization.SOFT_PURR, CatVocalization.RELAX_SOUND), 0.95f, -2f,
            text("Prrr… okay. I'm calm.", "पुर्र… ठीक है, मैं शांत हूँ।", "Prrr… vale, estoy tranquilo.",
                "Prrr… d'accord, je suis calme.", "Prrr… okay, ich bin ruhig.",
                "ゴロゴロ…うん、落ち着いた。", "呼噜…好，我平静了。", "خرخر… حسنًا، أنا هادئ."),
            "Comfort → slow purr loop, lowest gain"
        ),
        HumanIntent.SLEEPING to ResponseRecipe(
            listOf(CatVocalization.RELAX_SOUND, CatVocalization.SOFT_PURR), 0.92f, -3f,
            text("Prrrr… zzz.", "पुर्र… ज़्ज़्ज़।", "Prrrr… zzz.", "Prrrr… zzz.",
                "Prrrr… zzz.", "ゴロゴロ…すやすや。", "呼噜噜…呼呼。", "خرخر… نم."),
            "Sleeping → quiet relaxing purr, no meow"
        ),
        HumanIntent.COME_HERE to ResponseRecipe(
            listOf(CatVocalization.TRILL, CatVocalization.SOFT_ATTENTION), 1.07f, 0f,
            text("Brrt! Coming…", "ब्र्र्ट! आ रहा हूँ…", "¡Brrt! Ya voy…",
                "Brrt ! J'arrive…", "Brrt! Ich komme…",
                "ブルルッ！行くよ…", "啵噜！来了…", "بررت! قادم…"),
            "Come here → trill, the cat's 'follow me' sound"
        ),
        HumanIntent.STOP to ResponseRecipe(
            listOf(CatVocalization.SOFT_ATTENTION), 0.96f, -2f,
            text("Mrrp. Okay, stopping.", "म्ररप। ठीक है, रुक गया।", "Mrrp. Vale, paro.",
                "Mrrp. D'accord, j'arrête.", "Mrrp. Okay, ich höre auf.",
                "ムルッ。わかった、やめる。", "呜。好，停下。", "مررp. حسنًا، توقفت."),
            "Stop → single soft acknowledgement, no escalation"
        ),
        HumanIntent.GOOD_MORNING to ResponseRecipe(
            listOf(CatVocalization.FRIENDLY_GREETING, CatVocalization.EXCITED_CHIRP), 1.05f, 0f,
            text("Mrraow! Morning!", "म्याऊँ! सुबह बन गई!", "¡Miaaau! ¡Buenos días!",
                "Miaaou ! Bonjour !", "Miaau! Guten Morgen!",
                "ミャオ！おはよう！", "喵！早上好！", "مياو! صباح الخير!"),
            "Good morning → bright greeting plus a chirp"
        ),
        HumanIntent.GOOD_NIGHT to ResponseRecipe(
            listOf(CatVocalization.SOFT_PURR, CatVocalization.RELAX_SOUND), 0.94f, -3f,
            text("Prrr… night night.", "पुर्र… शुभ रात्रि।", "Prrr… buenas noches.",
                "Prrr… bonne nuit.", "Prrr… gute Nacht.",
                "ゴロゴロ…おやすみ。", "呼噜…晚安。", "خرخر… تصبح على خير."),
            "Good night → soft purr wind-down"
        ),
        HumanIntent.REASSURANCE to ResponseRecipe(
            listOf(CatVocalization.SOFT_PURR, CatVocalization.TRILL), 0.97f, -2f,
            text("Brrt… I know you're here.", "ब्र्र्ट… मुझे पता है तुम हो।", "Brrt… sé que estás aquí.",
                "Brrt… je sais que tu es là.", "Brrt… ich weiß, du bist da.",
                "ブルッ…そばにいるの、わかる。", "啵…我知道你在。", "بررت… أعرف أنك هنا."),
            "Reassurance → trill and purr, low intensity"
        ),
        HumanIntent.CUSTOM to ResponseRecipe(
            listOf(CatVocalization.SHORT_MEOW), 1.0f, -1f,
            text("Mrrp?", "म्ररप?", "¿Mrrp?", "Mrrp ?", "Mrrp?", "ムルッ？", "呜？", "مررp؟"),
            "Unrecognised intent → neutral questioning meow"
        )
    )

    fun plan(userText: String, intent: HumanIntent, confidence: Float, language: SupportedLanguage): CatIntentPlan {
        val recipe = recipes[intent] ?: recipes.getValue(HumanIntent.CUSTOM)
        return CatIntentPlan(
            intent = intent,
            confidence = confidence,
            vocalizations = recipe.vocalizations,
            pitchFactor = recipe.pitchFactor,
            gainDb = recipe.gainDb,
            reason = recipe.reason,
            displayText = recipe.texts[language] ?: recipe.texts.getValue(SupportedLanguage.ENGLISH),
            userText = userText,
            language = language
        )
    }
}
