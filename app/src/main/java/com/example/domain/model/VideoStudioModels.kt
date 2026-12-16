package com.example.domain.model

enum class VideoDurationOption(
    val minutes: Int,
    val label: String,
    val defaultSceneCount: Int
) {
    MIN_1(1, "1 min", 4),
    MIN_5(5, "5 min", 8),
    MIN_10(10, "10 min", 12),
    MIN_15(15, "15 min", 16),
    MIN_20(20, "20 min", 20),
    MIN_30(30, "30 min", 24);

    val secondsPerScene: Int
        get() = (minutes * 60) / defaultSceneCount

    companion object {
        fun fromMinutes(minutes: Int): VideoDurationOption =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_1
    }
}

enum class VideoLanguage(
    val displayName: String,
    val nativeLabel: String,
    val bcp47Tag: String
) {
    URDU("Urdu", "اردو", "ur-PK"),
    ROMAN_URDU("Roman Urdu", "Roman Urdu", "ur-PK"),
    HINDI("Hindi", "हिन्दी", "hi-IN"),
    ENGLISH("English", "English", "en-US");

    companion object {
        fun fromName(name: String): VideoLanguage =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ENGLISH
    }
}

enum class AspectRatioOption(
    val code: String,
    val label: String,
    val videoWidth: Int,
    val videoHeight: Int
) {
    PORTRAIT_9_16("9:16", "Vertical 720p", 720, 1280),
    LANDSCAPE_16_9("16:9", "Widescreen 720p", 1280, 720);

    val aspectFloat: Float
        get() = videoWidth.toFloat() / videoHeight.toFloat()

    companion object {
        fun fromCode(code: String): AspectRatioOption =
            entries.firstOrNull { it.code == code } ?: PORTRAIT_9_16
    }
}

enum class NarrationEmotion(val displayName: String, val directionHint: String) {
    STORYTELLING("Warm Storytelling", "warm, engaging storytelling tone"),
    CALM("Calm & Reflective", "calm, gentle, reflective pace"),
    DRAMATIC("Dramatic", "dramatic, expressive cinematic delivery"),
    SUSPENSEFUL("Suspenseful", "tense, mysterious, hushed suspenseful tone"),
    ENERGETIC("Energetic", "upbeat, lively, enthusiastic tone"),
    NEUTRAL("Clear Neutral", "clear, balanced documentary tone");

    companion object {
        fun fromName(name: String): NarrationEmotion =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STORYTELLING
    }
}

enum class VoiceGenderStyle(val label: String) {
    FEMALE("Female-style"),
    MALE("Male-style")
}

data class GeminiVoiceOption(
    val name: String,
    val genderStyle: VoiceGenderStyle,
    val description: String
)

object GeminiTtsVoiceCatalog {
    val builtInVoices: List<GeminiVoiceOption> = listOf(
        GeminiVoiceOption("Kore", VoiceGenderStyle.FEMALE, "Firm, clear & balanced narrator"),
        GeminiVoiceOption("Aoede", VoiceGenderStyle.FEMALE, "Breezy, expressive & melodic"),
        GeminiVoiceOption("Zephyr", VoiceGenderStyle.FEMALE, "Bright, crisp & uplifting"),
        GeminiVoiceOption("Leda", VoiceGenderStyle.FEMALE, "Youthful, warm & gentle"),
        GeminiVoiceOption("Callirrhoe", VoiceGenderStyle.FEMALE, "Easy-going, natural conversational"),
        GeminiVoiceOption("Autonoe", VoiceGenderStyle.FEMALE, "Bright, articulate & composed"),
        GeminiVoiceOption("Despina", VoiceGenderStyle.FEMALE, "Smooth, polished & calm"),
        GeminiVoiceOption("Erinome", VoiceGenderStyle.FEMALE, "Clear, focused documentary voice"),
        GeminiVoiceOption("Laomedeia", VoiceGenderStyle.FEMALE, "Upbeat, lively & friendly"),
        GeminiVoiceOption("Achernar", VoiceGenderStyle.FEMALE, "Soft, serene & reflective"),
        GeminiVoiceOption("Pulcherrima", VoiceGenderStyle.FEMALE, "Forward, confident presenter"),
        GeminiVoiceOption("Vindemiatrix", VoiceGenderStyle.FEMALE, "Gentle, soothing storytelling"),
        GeminiVoiceOption("Gacrux", VoiceGenderStyle.FEMALE, "Mature, poised & authoritative"),
        GeminiVoiceOption("Sulafat", VoiceGenderStyle.FEMALE, "Warm, welcoming & rich"),
        GeminiVoiceOption("Puck", VoiceGenderStyle.MALE, "Upbeat, energetic & charismatic"),
        GeminiVoiceOption("Charon", VoiceGenderStyle.MALE, "Informative, deep & steady"),
        GeminiVoiceOption("Fenrir", VoiceGenderStyle.MALE, "Excitable, bold & dynamic"),
        GeminiVoiceOption("Orus", VoiceGenderStyle.MALE, "Firm, resonant & dramatic"),
        GeminiVoiceOption("Enceladus", VoiceGenderStyle.MALE, "Breathy, atmospheric & intimate"),
        GeminiVoiceOption("Iapetus", VoiceGenderStyle.MALE, "Clear, grounded & reassuring"),
        GeminiVoiceOption("Umbriel", VoiceGenderStyle.MALE, "Easy-going, relaxed narrator"),
        GeminiVoiceOption("Algieba", VoiceGenderStyle.MALE, "Smooth, classic broadcast tone"),
        GeminiVoiceOption("Algenib", VoiceGenderStyle.MALE, "Gravelly, intense & cinematic"),
        GeminiVoiceOption("Rasalgethi", VoiceGenderStyle.MALE, "Informative, articulate & crisp"),
        GeminiVoiceOption("Alnilam", VoiceGenderStyle.MALE, "Firm, strong & commanding"),
        GeminiVoiceOption("Schedar", VoiceGenderStyle.MALE, "Even, steady & trustworthy"),
        GeminiVoiceOption("Achird", VoiceGenderStyle.MALE, "Friendly, approachable & warm"),
        GeminiVoiceOption("Zubenelgenubi", VoiceGenderStyle.MALE, "Casual, natural storyteller"),
        GeminiVoiceOption("Sadachbia", VoiceGenderStyle.MALE, "Lively, vibrant & expressive"),
        GeminiVoiceOption("Sadaltager", VoiceGenderStyle.MALE, "Knowledgeable, calm mentor")
    )

    fun findByName(name: String): GeminiVoiceOption =
        builtInVoices.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: builtInVoices.first()
}

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    GENERATING("In Progress"),
    PAUSED("Paused"),
    COMPLETED("MP4 Ready"),
    ERROR("Attention Needed");

    companion object {
        fun fromName(name: String): ProjectStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DRAFT
    }
}

enum class AssetStatus(val label: String) {
    PENDING("Pending"),
    AI_READY("AI Ready"),
    MANUAL_READY("Imported"),
    ERROR("Error");

    fun isReady(): Boolean = this == AI_READY || this == MANUAL_READY

    companion object {
        fun fromName(name: String): AssetStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PENDING
    }
}
