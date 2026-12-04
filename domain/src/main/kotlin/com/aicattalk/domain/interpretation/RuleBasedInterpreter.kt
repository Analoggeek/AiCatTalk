package com.aicattalk.domain.interpretation

import com.aicattalk.core.model.AcousticFeatures
import com.aicattalk.core.model.CatMood
import com.aicattalk.core.model.CatProfile
import com.aicattalk.core.model.CatSoundType
import com.aicattalk.core.model.InterpretationSource
import com.aicattalk.core.model.MoodInterpretation
import com.aicattalk.core.model.SoundClassification
import com.aicattalk.core.model.SupportedLanguage
import com.aicattalk.core.model.WeightedMood
import javax.inject.Inject

/**
 * Offline, explainable interpretation from (a) the acoustic classification and
 * (b) measurable acoustic evidence. Works with zero network and no model file.
 *
 * This is deliberately a *plausibility* engine, not a translation engine:
 * it reports what the acoustics are consistent with, lists a competing
 * hypothesis, and always states its evidence. Confidence is derived from the
 * classifier plus agreement of secondary cues, never inflated to look smart.
 */
class RuleBasedInterpreter @Inject constructor() {

    /** Priors per vocalisation: which moods are acoustically consistent, and how strongly. */
    private val moodPriors: Map<CatSoundType, List<Pair<CatMood, Float>>> = mapOf(
        CatSoundType.MEOW to listOf(
            CatMood.ATTENTION_SEEKING to 0.30f,
            CatMood.HUNGRY to 0.20f,
            CatMood.INTERESTED to 0.18f,
            CatMood.PLAYFUL to 0.12f,
            CatMood.POSSIBLE_DISCOMFORT to 0.12f
        ),
        CatSoundType.PURR to listOf(
            CatMood.RELAXED to 0.58f,
            CatMood.ATTENTION_SEEKING to 0.22f,
            CatMood.POSSIBLE_DISCOMFORT to 0.20f
        ),
        CatSoundType.HISS to listOf(
            CatMood.DEFENSIVE to 0.55f,
            CatMood.FEARFUL to 0.30f,
            CatMood.IRRITATED to 0.15f
        ),
        CatSoundType.GROWL to listOf(
            CatMood.DEFENSIVE to 0.42f,
            CatMood.IRRITATED to 0.33f,
            CatMood.FEARFUL to 0.25f
        ),
        CatSoundType.CHIRP to listOf(
            CatMood.EXCITED to 0.48f,
            CatMood.INTERESTED to 0.32f,
            CatMood.PLAYFUL to 0.20f
        ),
        CatSoundType.TRILL to listOf(
            CatMood.INTERESTED to 0.40f,
            CatMood.ATTENTION_SEEKING to 0.34f,
            CatMood.EXCITED to 0.26f
        ),
        CatSoundType.DISTRESS to listOf(
            CatMood.POSSIBLE_DISCOMFORT to 0.55f,
            CatMood.FEARFUL to 0.25f,
            CatMood.ATTENTION_SEEKING to 0.20f
        ),
        CatSoundType.UNKNOWN to listOf(
            CatMood.UNKNOWN to 1.0f
        )
    )

    fun interpret(
        classification: SoundClassification,
        features: AcousticFeatures,
        language: SupportedLanguage,
        catProfile: CatProfile? = null,
        recentMoods: List<CatMood> = emptyList()
    ): MoodInterpretation {
        if (classification.soundType == CatSoundType.UNKNOWN || classification.confidence < 0.25f) {
            return unclear(language, classification.confidence)
        }

        val priors = moodPriors.getValue(classification.soundType)
        val adjusted = priors.map { (mood, prior) ->
            var score = prior
            // --- secondary acoustic evidence ---
            score *= acousticMultiplier(mood, features)
            // --- recency: cats repeat requests, so a mood seen in the last few turns is likelier
            if (mood in recentMoods.take(3)) score *= 1.18f
            // --- profile hints, only as a mild prior — never as certainty ---
            catProfile?.let { p ->
                if (mood == CatMood.HUNGRY && p.personality == CatProfile.Personality.BOSSY) score *= 1.10f
                if (mood == CatMood.PLAYFUL && p.personality == CatProfile.Personality.PLAYFUL) score *= 1.10f
                if (mood == CatMood.RELAXED && p.personality == CatProfile.Personality.CALM) score *= 1.08f
                if (mood == CatMood.ATTENTION_SEEKING && p.personality == CatProfile.Personality.AFFECTIONATE) score *= 1.08f
            }
            mood to score
        }.sortedByDescending { it.second }

        val total = adjusted.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1e-4f)
        val normalised = adjusted.map { WeightedMood(it.first, (it.second / total).coerceIn(0f, 1f)) }
        val best = normalised.first()

        // Overall confidence = classifier confidence × evidence agreement, capped.
        val agreement = adjusted.take(2).map { it.second }.sum() / total
        var confidence = (classification.confidence * (0.62f + 0.38f * agreement)).coerceIn(0.05f, 0.92f)

        if (confidence < SoundClassification.CONFIDENCE_UNCERTAIN_THRESHOLD) {
            return unclear(language, confidence)
        }

        val second = normalised.getOrNull(1)
        val explanation = buildExplanation(classification, features)
        val distress = classification.soundType == CatSoundType.DISTRESS ||
            (best.mood.isNegativeArousal && features.rmsEnergy > 0.35f)

        return MoodInterpretation(
            mood = best.mood,
            confidence = confidence,
            interpretation = interpretationText(best.mood, language, catProfile?.name),
            alternative = second?.let { alt -> alternativeText(alt.mood, language) },
            explanation = explanation,
            suggestedAction = suggestedAction(best.mood, language),
            source = InterpretationSource.RULE_BASED,
            alternatives = normalised.take(3),
            isDistressFlagged = distress,
            veterinaryAdvice = if (distress || best.mood == CatMood.POSSIBLE_DISCOMFORT) AiResponseValidator.VETERINARY_ADVICE else null
        )
    }

    /** Acoustic multipliers encode real, measurable contrasts, not vibes. */
    private fun acousticMultiplier(mood: CatMood, f: AcousticFeatures): Float = when (mood) {
        CatMood.RELAXED -> when {
            f.pitchVariation < 0.12f && f.energyVariation < 0.10f -> 1.6f
            f.energyVariation < 0.20f -> 1.15f
            else -> 0.8f
        }
        CatMood.ATTENTION_SEEKING -> when {
            f.durationMs in 350..1500 && f.fundamentalHz in 300f..900f -> 1.4f
            f.burstCount >= 2 -> 1.2f
            else -> 1f
        }
        CatMood.HUNGRY -> when {
            f.burstCount >= 2 && f.durationMs in 300..1200 -> 1.35f
            f.energyVariation > 0.25f -> 0.85f
            else -> 1f
        }
        CatMood.POSSIBLE_DISCOMFORT -> when {
            f.fundamentalHz > 600f && f.spectralCentroidHz > 2500f -> 1.5f
            f.rmsEnergy > 0.5f && f.energyVariation < 0.12f -> 1.2f
            else -> 0.9f
        }
        CatMood.DEFENSIVE, CatMood.FEARFUL -> when {
            f.zeroCrossingRate > 0.18f && f.fundamentalHz < 400f -> 1.5f
            f.spectralCentroidHz > 3000f -> 1.2f
            else -> 1f
        }
        CatMood.IRRITATED -> when {
            f.rmsEnergy > 0.4f && f.zeroCrossingRate > 0.12f -> 1.4f
            else -> 1f
        }
        CatMood.EXCITED -> when {
            f.pitchVariation > 0.18f && f.burstCount >= 3 -> 1.5f
            f.fundamentalHz > 700f -> 1.2f
            else -> 1f
        }
        CatMood.PLAYFUL -> when {
            f.durationMs < 700 && f.pitchVariation > 0.15f -> 1.3f
            else -> 1f
        }
        CatMood.INTERESTED -> when {
            f.durationMs in 400..1000 && f.pitchVariation < 0.25f -> 1.25f
            else -> 1f
        }
        CatMood.UNKNOWN -> 1f
    }

    private fun buildExplanation(c: SoundClassification, f: AcousticFeatures): String = buildString {
        append("Acoustic reading: ${c.soundType.displayName.lowercase()} at ${(c.confidence * 100).toInt()}% match")
        append(" · ${f.durationMs} ms · pitch ≈ ${f.fundamentalHz.toInt()} Hz")
        append(" · ${f.burstCount} vocal burst${if (f.burstCount == 1) "" else "s"}")
        append(" · spectral centroid ${f.spectralCentroidHz.toInt()} Hz")
        append(". ")
        if (c.confidence < 0.6f) append("Confidence is moderate, so treat this as one plausible reading among several. ")
        append("Cat vocalisations are not a fixed language; these are interpretations from sound features only.")
    }

    private fun unclear(language: SupportedLanguage, confidence: Float): MoodInterpretation =
        MoodInterpretation(
            mood = CatMood.UNKNOWN,
            confidence = confidence,
            interpretation = null,
            explanation = "The sound didn't match a known cat vocalisation pattern strongly enough to interpret.",
            suggestedAction = tr(
                language,
                "Record again in a quiet room, close to your cat, for 2–5 seconds.",
                "कृपया शांत कमरे में, अपनी बिल्ली के पास, 2–5 सेकंड का फिर से रिकॉर्ड करें।",
                "Graba otra vez en una habitación tranquila, cerca de tu gato, durante 2–5 segundos.",
                "Enregistrez à nouveau dans une pièce calme, près de votre chat, pendant 2 à 5 secondes.",
                "Nimm erneut auf: leiser Raum, nah bei deiner Katze, 2–5 Sekunden.",
                "静かな部屋で、猫の近くで2〜5秒もう一度録音してください。",
                "请在安静的房间里，靠近猫咪，重新录制2–5秒。",
                "سجّل مرة أخرى في غرفة هادئة وقريبة من قطتك لمدة 2–5 ثوانٍ."
            ),
            source = InterpretationSource.ON_DEVICE_CLASSIFIER,
            isDistressFlagged = false
        )

    private fun interpretationText(mood: CatMood, lang: SupportedLanguage, catName: String?): String {
        // No profile: refer to "your cat" so sentences are grammatical, never " may be…".
        val who = catName?.takeIf { it.isNotBlank() } ?: "your cat"
        return when (mood) {
            CatMood.RELAXED -> tr(lang,
                "$who may be relaxed and content.".trim(),
                "${who} शांत और संतुष्ट हो सकती/सकता है।",
                "${who} puede estar tranquilo y contento.",
                "${who} semble détendu et content.",
                "${who} wirkt entspannt und zufrieden.",
                "${who}はリラックスして満足しているかもしれません。",
                "${who}可能很放松、很满足。",
                "قد يكون ${who} مرتاحًا وسعيدًا.")
            CatMood.INTERESTED -> tr(lang,
                "$who may be curious about something in the room.".trim(),
                "${who} कमरे में किसी चीज़ को लेकर उत्सुक हो सकती/सकता है।",
                "${who} puede sentir curiosidad por algo de la habitación.",
                "${who} est peut-être curieux de quelque chose dans la pièce.",
                "${who} ist vielleicht neugierig auf etwas im Raum.",
                "${who}は部屋の何かに興味を持っているかもしれません。",
                "${who}可能对房间里的某样东西感到好奇。",
                "قد يكون ${who} فضوليًا تجاه شيء في الغرفة.")
            CatMood.ATTENTION_SEEKING -> tr(lang,
                "$who may be asking for your attention or company.".trim(),
                "${who} आपका ध्यान या साथ चाह रही/रहा हो सकता है।",
                "${who} puede estar pidiendo tu atención o compañía.",
                "${who} cherche peut-être votre attention ou votre compagnie.",
                "${who} bittet vielleicht um Aufmerksamkeit oder Nähe.",
                "${who}はかまってほしいのかもしれません。",
                "${who}可能想要你的关注或陪伴。",
                "قد يكون ${who} يطلب انتباهك أو صحبتك.")
            CatMood.EXCITED -> tr(lang,
                "$who may be excited or highly stimulated.".trim(),
                "${who} उत्साहित या बहुत सक्रिय हो सकती/सकता है।",
                "${who} puede estar emocionado o muy activado.",
                "${who} semble excité ou très stimulé.",
                "${who} ist vielleicht aufgeregt oder sehr aktiviert.",
                "${who}は興奮している可能性があります。",
                "${who}可能很兴奋。",
                "قد يكون ${who} متحمسًا.")
            CatMood.HUNGRY -> tr(lang,
                "$who may be hungry or expecting a meal.".trim(),
                "हो सकता है ${who} को भूख लगी हो या खाने की उम्मीद हो।",
                "${who} puede tener hambre o esperar comida.",
                "${who} a peut-être faim ou attend son repas.",
                "Vielleicht hat ${who} Hunger oder erwartet Futter.",
                "${who}はお腹が空いているか、ごはんを待っているかもしれません。",
                "${who}可能饿了或在等饭。",
                "قد يكون ${who} جائعًا أو ينتظر الطعام.")
            CatMood.PLAYFUL -> tr(lang,
                "$who may be in a playful mood.".trim(),
                "${who} खेलने के मूड में हो सकती/सकता है।",
                "${who} puede tener ganas de jugar.",
                "${who} a peut-être envie de jouer.",
                "${who} ist vielleicht verspielt.",
                "${who}は遊びたいのかもしれません。",
                "${who}可能想玩耍。",
                "قد يكون ${who} في مزاج للعب.")
            CatMood.FEARFUL -> tr(lang,
                "$who may feel uneasy or frightened.".trim(),
                "${who} असहज या डरा हुआ महसूस कर रही/रहा हो सकता है।",
                "${who} puede sentirse inquieto o asustado.",
                "${who} peut se sentir inquiet ou effrayé.",
                "${who} fühlt sich vielleicht unwohl oder ängstlich.",
                "${who}は不安や恐怖を感じているかもしれません。",
                "${who}可能感到不安或害怕。",
                "قد يكون ${who} يشعر بالقلق أو الخوف.")
            CatMood.IRRITATED -> tr(lang,
                "$who may be irritated or over-stimulated.".trim(),
                "${who} चिढ़ा हुआ या ज़्यादा उत्तेजित हो सकता है।",
                "${who} puede estar irritado o sobreestimulado.",
                "${who} est peut-être irrité ou surstimulé.",
                "${who} ist vielleicht gereizt oder überstimuliert.",
                "${who}はイライラしているか、刺激が強すぎるのかもしれません。",
                "${who}可能被惹恼或过度刺激。",
                "قد يكون ${who} منزعجًا أو مفرط التحفيز.")
            CatMood.DEFENSIVE -> tr(lang,
                "$who may be feeling defensive or warning you off.".trim(),
                "${who} रक्षात्मक महसूस कर रही/रहा हो सकता है या चेतावनी दे रहा है।",
                "${who} puede sentirse a la defensiva o estar advirtiéndote.",
                "${who} se sent peut-être sur la défensive ou vous avertit.",
                "${who} fühlt sich vielleicht verteidigungsbereit oder warnt dich.",
                "${who}は身構えているか、警告しているかもしれません。",
                "${who}可能处于防御状态或在警告你。",
                "قد يكون ${who} في حالة دفاعية أو يحذرك.")
            CatMood.POSSIBLE_DISCOMFORT -> tr(lang,
                "$who may be uncomfortable — this sound is worth watching.".trim(),
                "हो सकता है ${who} असहज हो — इस आवाज़ पर ध्यान दें।",
                "${who} puede estar incómodo: conviene observar.",
                "${who} n'est peut-être pas à l'aise — à surveiller.",
                "${who} fühlt sich vielleicht unwohl — das sollten Sie beobachten.",
                "${who}は不快を感じているかもしれません。様子を見てください。",
                "${who}可能感到不适——值得留意。",
                "قد يكون ${who} غير مرتاح — من الأفضل مراقبته.")
            CatMood.UNKNOWN -> tr(lang, "The meaning is unclear.", "अर्थ स्पष्ट नहीं है।", "El significado no está claro.",
                "Le sens n'est pas clair.", "Die Bedeutung ist unklar.", "意味ははっきりしません。", "含义不明确。", "المعنى غير واضح.")
        }
    }

    private fun alternativeText(mood: CatMood, lang: SupportedLanguage): String {
        val core = interpretationText(mood, lang, null)
        val prefix = tr(lang, "It could also be: ", "यह भी हो सकता है: ", "También podría ser: ",
            "Cela pourrait aussi être : ", "Es könnte auch sein: ", "別の可能性：", "也可能是：", "قد يكون أيضًا: ")
        return prefix + core
    }

    private fun tr(
        lang: SupportedLanguage,
        en: String, hi: String, es: String, fr: String, de: String, ja: String, zh: String, ar: String
    ): String = when (lang) {
        SupportedLanguage.ENGLISH -> en
        SupportedLanguage.HINDI, SupportedLanguage.HINGLISH -> hi
        SupportedLanguage.SPANISH -> es
        SupportedLanguage.FRENCH -> fr
        SupportedLanguage.GERMAN -> de
        SupportedLanguage.JAPANESE -> ja
        SupportedLanguage.CHINESE -> zh
        SupportedLanguage.ARABIC -> ar
    }
}
