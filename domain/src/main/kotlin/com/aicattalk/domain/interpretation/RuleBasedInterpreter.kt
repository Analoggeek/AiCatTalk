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
                "Shaant kamre mein, billi ke paas, 2–5 second ka phir se record karein.",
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
                "${who} relaxed aur khush lag raha hai.",
                "${who} puede estar tranquilo y contento.",
                "${who} semble détendu et content.",
                "${who} wirkt entspannt und zufrieden.",
                "${who}はリラックスして満足しているかもしれません。",
                "${who}可能很放松、很满足。",
                "قد يكون ${who} مرتاحًا وسعيدًا.")
            CatMood.INTERESTED -> tr(lang,
                "$who may be curious about something in the room.".trim(),
                "${who} कमरे में किसी चीज़ को लेकर उत्सुक हो सकती/सकता है।",
                "${who} ko room mein kisi cheez mein interest hai.",
                "${who} puede sentir curiosidad por algo de la habitación.",
                "${who} est peut-être curieux de quelque chose dans la pièce.",
                "${who} ist vielleicht neugierig auf etwas im Raum.",
                "${who}は部屋の何かに興味を持っているかもしれません。",
                "${who}可能对房间里的某样东西感到好奇。",
                "قد يكون ${who} فضوليًا تجاه شيء في الغرفة.")
            CatMood.ATTENTION_SEEKING -> tr(lang,
                "$who may be asking for your attention or company.".trim(),
                "${who} आपका ध्यान या साथ चाह रही/रहा हो सकता है।",
                "${who} aapka dhyaan ya saath maang raha hai.",
                "${who} puede estar pidiendo tu atención o compañía.",
                "${who} cherche peut-être votre attention ou votre compagnie.",
                "${who} bittet vielleicht um Aufmerksamkeit oder Nähe.",
                "${who}はかまってほしいのかもしれません。",
                "${who}可能想要你的关注或陪伴。",
                "قد يكون ${who} يطلب انتباهك أو صحبتك.")
            CatMood.EXCITED -> tr(lang,
                "$who may be excited or highly stimulated.".trim(),
                "${who} उत्साहित या बहुत सक्रिय हो सकती/सकता है।",
                "${who} excited ya bahut udyogi lag raha hai.",
                "${who} puede estar emocionado o muy activado.",
                "${who} semble excité ou très stimulé.",
                "${who} ist vielleicht aufgeregt oder sehr aktiviert.",
                "${who}は興奮している可能性があります。",
                "${who}可能很兴奋。",
                "قد يكون ${who} متحمسًا.")
            CatMood.HUNGRY -> tr(lang,
                "$who may be hungry or expecting a meal.".trim(),
                "हो सकता है ${who} को भूख लगी हो या खाने की उम्मीद हो।",
                "${who} bhookha hai ya khaane ka intezaar kar raha hai.",
                "${who} puede tener hambre o esperar comida.",
                "${who} a peut-être faim ou attend son repas.",
                "Vielleicht hat ${who} Hunger oder erwartet Futter.",
                "${who}はお腹が空いているか、ごはんを待っているかもしれません。",
                "${who}可能饿了或在等饭。",
                "قد يكون ${who} جائعًا أو ينتظر الطعام.")
            CatMood.PLAYFUL -> tr(lang,
                "$who may be in a playful mood.".trim(),
                "${who} खेलने के मूड में हो सकती/सकता है।",
                "${who} playful mood mein hai.",
                "${who} puede tener ganas de jugar.",
                "${who} a peut-être envie de jouer.",
                "${who} ist vielleicht verspielt.",
                "${who}は遊びたいのかもしれません。",
                "${who}可能想玩耍。",
                "قد يكون ${who} في مزاج للعب.")
            CatMood.FEARFUL -> tr(lang,
                "$who may feel uneasy or frightened.".trim(),
                "${who} असहज या डरा हुआ महसूस कर रही/रहा हो सकता है।",
                "${who} asahaj ya daraa hua lag raha hai.",
                "${who} puede sentirse inquieto o asustado.",
                "${who} peut se sentir inquiet ou effrayé.",
                "${who} fühlt sich vielleicht unwohl oder ängstlich.",
                "${who}は不安や恐怖を感じているかもしれません。",
                "${who}可能感到不安或害怕。",
                "قد يكون ${who} يشعر بالقلق أو الخوف.")
            CatMood.IRRITATED -> tr(lang,
                "$who may be irritated or over-stimulated.".trim(),
                "${who} चिढ़ा हुआ या ज़्यादा उत्तेजित हो सकता है।",
                "${who} chidchida ya over-stimulated lag raha hai.",
                "${who} puede estar irritado o sobreestimulado.",
                "${who} est peut-être irrité ou surstimulé.",
                "${who} ist vielleicht gereizt oder überstimuliert.",
                "${who}はイライラしているか、刺激が強すぎるのかもしれません。",
                "${who}可能被惹恼或过度刺激。",
                "قد يكون ${who} منزعجًا أو مفرط التحفيز.")
            CatMood.DEFENSIVE -> tr(lang,
                "$who may be feeling defensive or warning you off.".trim(),
                "${who} रक्षात्मक महसूस कर रही/रहा हो सकता है या चेतावनी दे रहा है।",
                "${who} defensive hai ya warning de raha hai.",
                "${who} puede sentirse a la defensiva o estar advirtiéndote.",
                "${who} se sent peut-être sur la défensive ou vous avertit.",
                "${who} fühlt sich vielleicht verteidigungsbereit oder warnt dich.",
                "${who}は身構えているか、警告しているかもしれません。",
                "${who}可能处于防御状态或在警告你。",
                "قد يكون ${who} في حالة دفاعية أو يحذرك.")
            CatMood.POSSIBLE_DISCOMFORT -> tr(lang,
                "$who may be uncomfortable — this sound is worth watching.".trim(),
                "हो सकता है ${who} असहज हो — इस आवाज़ पर ध्यान दें।",
                "${who} takleef mein ho sakta hai — is awaaz par dhyaan dena.",
                "${who} puede estar incómodo: conviene observar.",
                "${who} n'est peut-être pas à l'aise — à surveiller.",
                "${who} fühlt sich vielleicht unwohl — das sollten Sie beobachten.",
                "${who}は不快を感じているかもしれません。様子を見てください。",
                "${who}可能感到不适——值得留意。",
                "قد يكون ${who} غير مرتاح — من الأفضل مراقبته.")
            CatMood.UNKNOWN -> tr(lang, "The meaning is unclear.", "अर्थ स्पष्ट नहीं है।", "Matlab saaf nahi hai.", "El significado no está claro.",
                "Le sens n'est pas clair.", "Die Bedeutung ist unklar.", "意味ははっきりしません。", "含义不明确。", "المعنى غير واضح.")
        }
    }

    /**
     * One concrete, safe next step per mood, localised. Actions are deliberately
     * observational — offer, don't force. Nothing here prescribes medication or
     * diagnoses an illness.
     */
    private fun suggestedAction(mood: CatMood, lang: SupportedLanguage): String = when (mood) {
        CatMood.RELAXED -> tr(lang,
            "Nothing is needed — let your cat rest.",
            "कुछ करने की ज़रूरत नहीं — बिल्ली को आराम करने दें।",
            "Kuch karne ki zaroorat nahi — billi ko aaram karne do.",
            "No hace falta nada: deja que tu gato descanse.",
            "Rien à faire : laissez votre chat se reposer.",
            "Nichts nötig – lassen Sie Ihre Katze ruhen.",
            "何もする必要はありません。ゆっくり休ませてあげてください。",
            "不需要做什么，让你的猫休息就好。",
            "لا حاجة لفعل شيء — اترك قطتك تستريح.")
        CatMood.INTERESTED -> tr(lang,
            "Look where your cat is looking; something there has its attention.",
            "देखें बिल्ली कहाँ देख रही है — वहाँ कुछ उसका ध्यान खींच रहा है।",
            "Dekho billi kahan dekh rahi hai — wahan kuch uska dhyaan kheench raha hai.",
            "Mira hacia donde mira tu gato: algo le ha llamado la atención.",
            "Regardez où votre chat regarde : quelque chose a retenu son attention.",
            "Schauen Sie, wohin Ihre Katze schaut – etwas dort interessiert sie.",
            "猫が見ている先を見てみてください。何かに興味を持っています。",
            "看看你的猫在注视哪里，那里有吸引它的东西。",
            "انظر إلى حيث تنظر قطتك؛ هناك شيء جذب انتباهها.")
        CatMood.ATTENTION_SEEKING -> tr(lang,
            "Spend a minute with your cat — talk to it or offer a short play session.",
            "एक मिनट बिल्ली के साथ बिताएं — बात करें या थोड़ा खेलें।",
            "Ek minute billi ke saath bitao — baat karo ya thoda khelo.",
            "Pasa un minuto con tu gato: háblale u ofrece un juego corto.",
            "Passez une minute avec votre chat : parlez-lui ou jouez un peu.",
            "Verbringen Sie eine Minute mit Ihrer Katze – sprechen Sie oder spielen Sie kurz.",
            "1分だけ一緒に過ごしてください。話しかけるか、少し遊んであげましょう。",
            "陪你的猫待一分钟：跟它说说话，或玩一小会儿。",
            "اقضِ دقيقة مع قطتك — تحدث إليها أو العب معها قليلًا.")
        CatMood.EXCITED -> tr(lang,
            "Join in — this is a good moment for play.",
            "साथ दें — खेलने का अच्छा समय है।",
            "Saath do — khelne ka accha samay hai.",
            "Únete: es buen momento para jugar.",
            "Participez : c'est le bon moment pour jouer.",
            "Machen Sie mit – ein guter Moment zum Spielen.",
            "一緒に遊びましょう。遊ぶのに良いタイミングです。",
            "一起玩吧，现在正是玩耍的好时机。",
            "شاركها اللعب — هذا وقت مناسب للعب.")
        CatMood.HUNGRY -> tr(lang,
            "Check the feeding schedule before offering food; cats also meow for company.",
            "खाना देने से पहले समय-सारणी देखें; बिल्लियाँ साथ के लिए भी म्याऊँ करती हैं।",
            "Khaana dene se pehle feeding schedule dekho; billiyan saath ke liye bhi miaau karti hain.",
            "Revisa el horario de comidas antes de ofrecer comida; también maúllan por compañía.",
            "Vérifiez l'heure du repas avant de servir ; un chat miaule aussi pour de la compagnie.",
            "Prüfen Sie zuerst den Fütterungsplan – Katzen miauen auch nach Gesellschaft.",
            "食事の前に給餌の時間を確認してください。甘え鳴きのこともあります。",
            "喂食前先看看喂食时间；猫也会为了陪伴而叫。",
            "تحقق من موعد الطعام قبل تقديم الطعام؛ فالقطط تموء أيضًا طلبًا للصحبة.")
        CatMood.PLAYFUL -> tr(lang,
            "Offer a toy and a few minutes of play.",
            "कोई खिलौना दें और कुछ मिनट खेलें।",
            "Ek toy do aur kuch minute khelo.",
            "Ofrece un juguete y unos minutos de juego.",
            "Proposez un jouet et quelques minutes de jeu.",
            "Bieten Sie ein Spielzeug und ein paar Minuten Spielzeit an.",
            "おもちゃを出して、少し一緒に遊んであげてください。",
            "给它一个玩具，陪它玩几分钟。",
            "قدم لها لعبة وبضع دقائق من اللعب.")
        CatMood.FEARFUL -> tr(lang,
            "Give space, lower your voice, and let your cat come to you.",
            "थोड़ी जगह दें, धीमी आवाज़ में बोलें, बिल्ली खुद आएगी।",
            "Thodi jagah do, dheemi awaaz mein bolo, billi khud aayegi.",
            "Dale espacio, baja la voz y deja que tu gato se acerque solo.",
            "Laissez de l'espace, baissez la voix et laissez votre chat venir.",
            "Geben Sie Raum, sprechen Sie leiser und lassen Sie die Katze selbst kommen.",
            "そっとしておいて、声を低くして、猫から近づいてくるのを待ちましょう。",
            "给它空间，放低声音，让猫自己靠近你。",
            "امنحها مساحة، واخفض صوتك، ودع قطتك تقترب بنفسها.")
        CatMood.IRRITATED -> tr(lang,
            "Stop what you are doing and step back for a moment.",
            "जो कर रहे हैं वह रोकें और थोड़ा पीछे हटें।",
            "Jo kar rahe ho woh roko aur thoda peeche hato.",
            "Deja de hacer lo que estés haciendo y retrocede un momento.",
            "Arrêtez ce que vous faites et reculez un instant.",
            "Hören Sie auf, was Sie tun, und treten Sie kurz zurück.",
            "今していることをやめて、少し下がってください。",
            "停下你正在做的事，先退开一会儿。",
            "توقف عما تفعله وتراجع قليلًا.")
        CatMood.DEFENSIVE -> tr(lang,
            "Give space and don't reach towards your cat right now.",
            "जगह दें और अभी बिल्ली की ओर हाथ न बढ़ाएं।",
            "Jagah do aur abhi billi ki taraf haath mat badhao.",
            "Dale espacio y no alargues la mano hacia tu gato ahora.",
            "Laissez de l'espace et ne tendez pas la main vers votre chat maintenant.",
            "Geben Sie Raum und greifen Sie jetzt nicht nach Ihrer Katze.",
            "スペースを空けて、今は手を伸ばさないでください。",
            "给它空间，现在不要伸手去摸它。",
            "امنحها مساحة ولا تمد يدك نحوها الآن.")
        CatMood.POSSIBLE_DISCOMFORT -> tr(lang,
            "Observe for a while. If it repeats or your cat hides, eats less, or moves " +
                "stiffly, contact a veterinarian.",
            "कुछ देर निरीक्षण करें। अगर यह दोहराए, बिल्ली छिपे, कम खाए या अकड़कर चले, तो पशु-चिकित्सक से मिलें।",
            "Kuch der observe karo. Agar yeh dohraye, billi chhupe, kam khaye ya akadkar chale, to vet se milo.",
            "Observa un rato. Si se repite, o tu gato se esconde, come menos o se mueve rígido, consulta a un veterinario.",
            "Observez un moment. Si cela se répète, ou si votre chat se cache, mange moins ou se déplace raide, consultez un vétérinaire.",
            "Beobachten Sie eine Weile. Wiederholt es sich, oder versteckt sich Ihre Katze, frisst weniger oder bewegt sich steif, wenden Sie sich an einen Tierarzt.",
            "しばらく様子を見てください。繰り返す場合や、隠れる・食欲がない・動きが硬い場合は獣医に相談を。",
            "先观察一会儿。如果反复出现，或猫躲藏、吃得少、动作僵硬，请联系兽医。",
            "راقبها لفترة. إذا تكرر ذلك، أو اختبأت قطتك، أو أكلت أقل، أو تحركت بتصلب، فاستشر طبيبًا بيطريًا.")
        CatMood.UNKNOWN -> tr(lang,
            "Record again in a quieter room, a little closer to your cat.",
            "शांत कमरे में थोड़ा पास जाकर फिर रिकॉर्ड करें।",
            "Shaant room mein thoda paas jaakar phir record karo.",
            "Graba otra vez en una habitación más tranquila y un poco más cerca.",
            "Enregistrez à nouveau dans une pièce plus calme, un peu plus près.",
            "Nehmen Sie in einem ruhigeren Raum und etwas näher an der Katze erneut auf.",
            "静かな部屋で、猫にもう少し近づいて録音し直してください。",
            "在更安静的房间里，靠近猫一点再录一次。",
            "سجّل مرة أخرى في غرفة أهدأ وعلى مقربة أكبر من قطتك.")
    }

    private fun alternativeText(mood: CatMood, lang: SupportedLanguage): String {
        val core = interpretationText(mood, lang, null)
        val prefix = tr(lang, "It could also be: ", "यह भी हो सकता है: ", "Yeh bhi ho sakta hai: ", "También podría ser: ",
            "Cela pourrait aussi être : ", "Es könnte auch sein: ", "別の可能性：", "也可能是：", "قد يكون أيضًا: ")
        return prefix + core
    }

    private fun tr(
        lang: SupportedLanguage,
        en: String, hi: String, hinglish: String, es: String, fr: String, de: String,
        ja: String, zh: String, ar: String
    ): String = when (lang) {
        SupportedLanguage.ENGLISH -> en
        SupportedLanguage.HINDI -> hi
        // Hinglish is Hindi in Latin script. Falling back to the Devanagari string
        // would hand a Hinglish user text they explicitly avoided.
        SupportedLanguage.HINGLISH -> hinglish
        SupportedLanguage.SPANISH -> es
        SupportedLanguage.FRENCH -> fr
        SupportedLanguage.GERMAN -> de
        SupportedLanguage.JAPANESE -> ja
        SupportedLanguage.CHINESE -> zh
        SupportedLanguage.ARABIC -> ar
    }
}
