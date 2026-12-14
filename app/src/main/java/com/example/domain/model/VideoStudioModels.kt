package com.example.domain.model

enum class VideoCategory(
    val displayName: String,
    val subtitle: String,
    val defaultVisualTone: String,
    val accentHex: Long
) {
    ISLAMIC(
        displayName = "Islamic",
        subtitle = "Reflections, Seerah & reminders",
        defaultVisualTone = "Warm golden lantern light, architectural arches, serene night sky",
        accentHex = 0xFF10B981
    ),
    CARTOON(
        displayName = "Cartoon",
        subtitle = "Expressive animated stories",
        defaultVisualTone = "Vibrant stylized 3D toon shading, clean outlines, expressive framing",
        accentHex = 0xFF38BDF8
    ),
    HORROR(
        displayName = "Horror",
        subtitle = "Atmospheric suspense & mystery",
        defaultVisualTone = "Foggy midnight shadows, cold rim lighting, suspenseful wide angles",
        accentHex = 0xFFF43F5E
    ),
    FUNNY(
        displayName = "Funny",
        subtitle = "Comedy skits & lighthearted tales",
        defaultVisualTone = "Bright punchy lighting, exaggerated reactions, energetic framing",
        accentHex = 0xFFF59E0B
    ),
    EDUCATIONAL(
        displayName = "Educational",
        subtitle = "Deep-dive explainers & tutorials",
        defaultVisualTone = "Crisp studio lighting, clean visual diagrams, focused composition",
        accentHex = 0xFF3B82F6
    ),
    STORY(
        displayName = "Story",
        subtitle = "Long-form narrative chapters",
        defaultVisualTone = "Cinematic film grain, atmospheric depth, dramatic character focus",
        accentHex = 0xFF8B5CF6
    ),
    GAMING(
        displayName = "Gaming",
        subtitle = "Lore recaps, guides & commentary",
        defaultVisualTone = "Neon cyber highlights, high-contrast action framing, HUD accents",
        accentHex = 0xFF06B6D4
    ),
    GENERAL(
        displayName = "General",
        subtitle = "Documentaries, vlogs & essays",
        defaultVisualTone = "Balanced editorial photography style, natural depth of field",
        accentHex = 0xFFA855F7
    );

    companion object {
        fun fromName(name: String): VideoCategory =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GENERAL
    }
}

enum class VideoDurationOption(
    val minutes: Int,
    val label: String,
    val defaultSceneCount: Int
) {
    MIN_1(1, "1 min", 4),
    MIN_5(5, "5 min", 10),
    MIN_10(10, "10 min", 15),
    MIN_15(15, "15 min", 20),
    MIN_20(20, "20 min", 24),
    MIN_30(30, "30 min", 30);

    val secondsPerScene: Int
        get() = (minutes * 60) / defaultSceneCount

    companion object {
        fun fromMinutes(minutes: Int): VideoDurationOption =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_5
    }
}

enum class VideoLanguage(
    val displayName: String,
    val nativeLabel: String,
    val bcp47Tag: String,
    val ttsNote: String
) {
    URDU(
        displayName = "Urdu",
        nativeLabel = "اردو",
        bcp47Tag = "ur-PK",
        ttsNote = "Uses device ur-PK voice if installed; supports custom audio import."
    ),
    ROMAN_URDU(
        displayName = "Roman Urdu",
        nativeLabel = "Roman Urdu",
        bcp47Tag = "ur-PK",
        ttsNote = "Uses ur-PK or en-IN phonetic pronunciation on device TTS."
    ),
    HINDI(
        displayName = "Hindi",
        nativeLabel = "हिन्दी",
        bcp47Tag = "hi-IN",
        ttsNote = "Uses device hi-IN voice pack for natural narration."
    ),
    ENGLISH(
        displayName = "English",
        nativeLabel = "English",
        bcp47Tag = "en-US",
        ttsNote = "Full native Android TTS support across all standard voices."
    );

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
    PORTRAIT_9_16("9:16", "Shorts / Reels", 720, 1280),
    LANDSCAPE_16_9("16:9", "YouTube Wide", 1280, 720),
    SQUARE_1_1("1:1", "Square Feed", 720, 720);

    val aspectFloat: Float
        get() = videoWidth.toFloat() / videoHeight.toFloat()

    companion object {
        fun fromCode(code: String): AspectRatioOption =
            entries.firstOrNull { it.code == code } ?: LANDSCAPE_16_9
    }
}

enum class WorkflowMode(val displayName: String, val badge: String) {
    AI_SAMPLE("AI Assist (Sample Preview)", "Firebase AI Needed"),
    MANUAL("Manual Studio Workflow", "100% Offline Ready");

    companion object {
        fun fromName(name: String): WorkflowMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: MANUAL
    }
}

enum class ProjectStatus(val label: String) {
    DRAFT("Draft"),
    GENERATING("In Progress"),
    PAUSED("Paused / Resumable"),
    COMPLETED("MP4 Ready"),
    ERROR("Needs Attention");

    companion object {
        fun fromName(name: String): ProjectStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DRAFT
    }
}

enum class AssetStatus(val label: String) {
    PENDING("Pending"),
    SAMPLE_READY("Sample Preview"),
    MANUAL_READY("Manual Ready"),
    DEVICE_READY("Device Ready"),
    ERROR("Error");

    fun isReady(): Boolean = this == SAMPLE_READY || this == MANUAL_READY || this == DEVICE_READY

    companion object {
        fun fromName(name: String): AssetStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PENDING
    }
}

data class TtsVoiceInfo(
    val name: String,
    val localeTag: String,
    val isNetworkConnectionRequired: Boolean
)

data class ServiceQuotaSummary(
    val serviceName: String,
    val availability: String,
    val quotaDetails: String,
    val billingPolicy: String
)
