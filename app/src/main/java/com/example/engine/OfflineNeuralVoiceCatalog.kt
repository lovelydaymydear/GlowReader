package com.example.engine


enum class NeuralTtsFamily(
    val id: String,
    val labelPt: String,
    val shortLabel: String,
    val descriptionPt: String
) {
    KOKORO(
        id = "KOKORO",
        labelPt = "Kokoro-82M Original (Sherpa-ONNX)",
        shortLabel = "Kokoro",
        descriptionPt = "Modelo neural Kokoro-82M original em precisão total FP32 (sem chiado INT8)"
    ),
    PARADEE(
        id = "PARADEE",
        labelPt = "Paradee-8M (ONNX Ultra-Rápido)",
        shortLabel = "Paradee",
        descriptionPt = "Sintetizador independente de 8M parâmetros via ONNX Runtime (~25–60× mais rápido que tempo real em CPU)"
    ),
    PARLER(
        id = "PARLER",
        labelPt = "Parler / Piper VITS Open Voices",
        shortLabel = "Piper VITS",
        descriptionPt = "Vozes neurais VITS dedicadas por idioma (28+ línguas via Sherpa-ONNX)"
    ),
    POCKET(
        id = "POCKET",
        labelPt = "Pocket TTS (Kyutai Zero-Shot)",
        shortLabel = "Pocket",
        descriptionPt = "Clonagem neural zero-shot da Kyutai Labs em CPU com áudio de referência 24 kHz"
    ),
    PHONON(
        id = "PHONON",
        labelPt = "Phonon (Gradium On-Device)",
        shortLabel = "Phonon",
        descriptionPt = "Vozes neurais Phonon da Gradium rodando no aparelho em CPU (rápido e offline)"
    ),
    KITTEN(
        id = "KITTEN",
        labelPt = "Kitten TTS 2 Nano (KittenML)",
        shortLabel = "Kitten",
        descriptionPt = "Vozes neurais leves da KittenML (17M) rodando offline em CPU via ONNX Runtime (24 kHz)"
    )
}

data class NeuralVoicePreset(
    val id: String,
    val displayName: String,
    val family: NeuralTtsFamily,
    val languageCode: String,
    val languageLabelPt: String,
    val gender: String,
    val styleNotePt: String,
    val kokoroSpeakerKey: String? = null,
    val kokoroSid: Int = -1,
    val kokoroLang: String = "",
    val piperSubPath: String? = null,
    val piperArchiveName: String? = null,
    val pocketPromptPath: String? = null,
    val estimatedMb: Int = 1,
    val supportsZeroShotClone: Boolean = false,
    val prosodyWarmth: Float = 0f,
    val prosodyPitchMul: Float = 1.0f,
    val phononVoiceName: String? = null,
    val phononVoiceFile: String? = null,
    val phononModelLang: String = "",
    val kittenVoiceKey: String? = null,
    val kittenModelLang: String = "",
    val paradeeVoiceKey: String? = null,
    val paradeePackKey: String = "",
    val paradeeModelFile: String? = null,
    val paradeeRemotePath: String? = null,
    val paradeeVoiceIndex: Int = 0
) {
    val isKokoroBacked: Boolean get() = family == NeuralTtsFamily.KOKORO && !kokoroSpeakerKey.isNullOrBlank() && kokoroSid >= 0
    val isParadeeBacked: Boolean get() = family == NeuralTtsFamily.PARADEE && !paradeeVoiceKey.isNullOrBlank() && paradeePackKey.isNotBlank() && !paradeeModelFile.isNullOrBlank()
    val isPiperBacked: Boolean get() = !piperArchiveName.isNullOrBlank()
    val isPocketBacked: Boolean get() = family == NeuralTtsFamily.POCKET && !pocketPromptPath.isNullOrBlank()
    val isPhononBacked: Boolean get() = family == NeuralTtsFamily.PHONON && !phononVoiceName.isNullOrBlank() && !phononVoiceFile.isNullOrBlank() && phononModelLang.isNotBlank()
    val isKittenBacked: Boolean get() = family == NeuralTtsFamily.KITTEN && !kittenVoiceKey.isNullOrBlank() && kittenModelLang.isNotBlank()
}

data class ClonedVoiceProfile(
    val id: String,
    val name: String,
    val languageCode: String,
    val baseVoiceId: String,
    val sampleAudioPath: String,
    val durationMs: Long,
    val medianF0Hz: Float,
    val pitchRatio: Float,
    val brightnessTilt: Float,
    val cadenceRate: Float,
    val referenceText: String = "",
    val styleEmbedding256: List<Float> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class NeuralModelCreatorCredit(
    val id: String,
    val projectName: String,
    val authors: String,
    val license: String,
    val sourceRepo: String,
    val rolePt: String
)

object OfflineNeuralVoiceCatalog {

    const val KOKORO_BASE_MODEL_ID = "__kokoro_base_82m__"
    const val POCKET_BASE_MODEL_ID = "__pocket_kyutai_base__"
    const val POCKET_LANG_MODEL_PREFIX = "__pocket_lang_"

    fun pocketLangModelId(langPrefix: String): String =
        "$POCKET_LANG_MODEL_PREFIX${langPrefix.substringBefore('-').lowercase().trim()}__"

    fun pocketLangLabelPt(langPrefix: String): String = when (langPrefix.substringBefore('-').lowercase().trim()) {
        "pt" -> "Português"
        "en" -> "Inglês"
        "es" -> "Espanhol"
        "fr" -> "Francês"
        "de" -> "Alemão"
        "it" -> "Italiano"
        "nl" -> "Holandês"
        else -> langPrefix.uppercase()
    }

    fun pocketLangDownloadMb(langPrefix: String): Int = when (langPrefix.substringBefore('-').lowercase().trim()) {
        "fr" -> 375
        "en" -> 115
        else -> 150
    }
    const val PARADEE_PREFIX = "paradee:"
    const val LEGACY_KOKORO_PARADEE_PREFIX = "kokoro_paradee:"
    const val PARADEE_PACK_PT_BR = "pt-br"
    const val PARADEE_PACK_MULTI = "multi-v1.3"
    const val PARADEE_PT_BR_BASE_MODEL_ID = "__paradee_base_pt_br__"
    const val PARADEE_MULTI_BASE_MODEL_ID = "__paradee_base_multi__"
    const val PARADEE_PT_BR_REPO = "eraldohug/Paradee-8M-PtBr"
    const val PARADEE_MULTI_REPO = "sahilmahendrakar/Paradee-8M-v1.3"

    fun paradeeRepoForPack(packKey: String): String = when (packKey.lowercase()) {
        PARADEE_PACK_PT_BR -> PARADEE_PT_BR_REPO
        else -> PARADEE_MULTI_REPO
    }

    fun paradeeFileUrl(packKey: String, remotePath: String): String =
        "https://huggingface.co/${paradeeRepoForPack(packKey)}/resolve/main/${remotePath.trimStart('/')}"

    fun paradeeTreeApiUrl(packKey: String): String =
        "https://huggingface.co/api/models/${paradeeRepoForPack(packKey)}/tree/main"
    const val PHONON_DEFAULT_LANG = "pt"
    const val PHONON_MULTILINGUAL_KEY = "multilingual"
    const val PHONON_MULTILINGUAL_REPO = "gradium/phonon-40m-multilingual"
    const val PHONON_MULTILINGUAL_REPO_URL = "https://huggingface.co/$PHONON_MULTILINGUAL_REPO"
    const val PHONON_MULTILINGUAL_FILES_URL = "https://huggingface.co/$PHONON_MULTILINGUAL_REPO/tree/main"
    const val PHONON_IMPORT_ACTION_ID = "__phonon_import__"
    const val PHONON_VOICES_BASE = "https://huggingface.co/gradium/phonon-voices/resolve/main/"
    val PHONON_SUPPORTED_LANGS: List<String> = listOf(
        "en", "pt", "es", "fr", "de", "it", "ar", "hi", "ja", "ko", "nl", "pl", "sv", "no", "fi"
    )
    const val KITTEN_DEFAULT_LANG = "pt"
    const val KITTEN_BASE_MODEL_ID = "__kitten_base_pt__"
    const val KITTEN_REPO_BASE = "https://huggingface.co/KittenML/kitten-tts-2-nano/resolve/main/"

    fun kittenModelFile(langPrefix: String): String =
        "kitten_tts_2_nano_${langPrefix.lowercase()}.onnx"

    fun kittenVoicesFile(langPrefix: String): String =
        "voices_${langPrefix.lowercase()}.npz"

    fun kittenFileUrl(fileName: String): String = "$KITTEN_REPO_BASE$fileName"

    fun phononBaseModelId(langPrefix: String): String = "__phonon_base_${langPrefix.lowercase()}__"

    /** Phonon 31m English is public (Apache 2.0); the other languages use Phonon 40m (CC BY-NC 4.0, gated). */
    fun phononModelRepo(langPrefix: String): String = when (val lang = langPrefix.lowercase()) {
        "en" -> "gradium/phonon-31m-en"
        PHONON_MULTILINGUAL_KEY -> PHONON_MULTILINGUAL_REPO
        else -> "gradium/phonon-40m-$lang"
    }

    fun phononRepoUrl(langPrefix: String): String =
        "https://huggingface.co/${phononModelRepo(langPrefix)}"

    fun phononModelFileUrl(langPrefix: String, fileName: String): String =
        "${phononRepoUrl(langPrefix)}/resolve/main/$fileName"

    fun phononVoiceUrl(preset: NeuralVoicePreset): String =
        "$PHONON_VOICES_BASE${preset.phononVoiceFile.orEmpty().trimStart('/')}"

    fun phononRequiresToken(langPrefix: String): Boolean = langPrefix.lowercase() != "en"

    const val SHERPA_RELEASES_BASE =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    const val KOKORO_ARCHIVE_URL =
        "${SHERPA_RELEASES_BASE}kokoro-multi-lang-v1_0.tar.bz2"
    const val POCKET_ARCHIVE_URL =
        "${SHERPA_RELEASES_BASE}sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2"
    const val KYUTAI_VOICES_BASE =
        "https://huggingface.co/kyutai/tts-voices/resolve/main/"
    const val KYUTAI_VOICES_TREE_API =
        "https://huggingface.co/api/models/kyutai/tts-voices/tree/main"
    const val HAEX_POCKET_BASE =
        "https://huggingface.co/haex-space/pocket-tts-sherpa-onnx/resolve/main/"
    const val HAEX_POCKET_TREE_API =
        "https://huggingface.co/api/models/haex-space/pocket-tts-sherpa-onnx/tree/main"

    val POCKET_SUPPORTED_LANG_PREFIXES: Set<String> = setOf("pt", "en", "es", "fr", "de", "it", "nl")

    val SUPPORTED_CLONE_LANGUAGES: List<Pair<String, String>> = listOf(
        "pt-BR" to "Português (Brasil)",
        "pt-PT" to "Português (Portugal)",
        "en-US" to "Inglês (EUA)",
        "es-ES" to "Espanhol",
        "fr-FR" to "Francês",
        "de-DE" to "Alemão",
        "it-IT" to "Italiano"
    )

    fun isPocketLanguageSupported(languageCode: String?): Boolean {
        val prefix = languageCode.orEmpty().substringBefore('-').lowercase()
        return prefix in POCKET_SUPPORTED_LANG_PREFIXES
    }

    fun piperArchiveUrl(archiveName: String): String =
        "$SHERPA_RELEASES_BASE$archiveName"

    fun kyutaiPromptUrl(promptPath: String): String =
        "$KYUTAI_VOICES_BASE$promptPath"

    val CREATOR_CREDITS: List<NeuralModelCreatorCredit> = listOf(
        NeuralModelCreatorCredit(
            id = "kokoro",
            projectName = "Kokoro-82M Multi-Lang v1.0 (FP32)",
            authors = "hexgrad • Yinghao Aaron Li (StyleTTS 2)",
            license = "Apache 2.0",
            sourceRepo = "huggingface.co/hexgrad/Kokoro-82M",
            rolePt = "Modelo neural original de 82M parâmetros em precisão total FP32 via Sherpa-ONNX (35 vozes em 9 idiomas)."
        ),
        NeuralModelCreatorCredit(
            id = "paradee_tts",
            projectName = "Paradee-8M v1.3",
            authors = "Sahil Mahendrakar",
            license = "Apache 2.0",
            sourceRepo = "github.com/sahilmahendrakar/paradee • huggingface.co/sahilmahendrakar/Paradee-8M-v1.3",
            rolePt = "Sintetizador independente ultraleve de 8M parâmetros (ONNX Runtime, ~8,5 MB INT8) com 8 vozes em inglês, espanhol, francês e hindi."
        ),
        NeuralModelCreatorCredit(
            id = "paradee_ptbr",
            projectName = "Paradee-8M-PtBr",
            authors = "eraldohug (baseado em Paradee-8M / Kokoro-82M)",
            license = "Apache 2.0",
            sourceRepo = "huggingface.co/eraldohug/Paradee-8M-PtBr",
            rolePt = "Modelos Paradee-8M dedicados para português do Brasil (~8,5 MB por voz: Dora e Alex)."
        ),
        NeuralModelCreatorCredit(
            id = "pocket_tts",
            projectName = "Pocket TTS (Kyutai Labs)",
            authors = "Kyutai Labs — Alexandre Défossez, Neil Zeghidour, Manu Orsini et al.",
            license = "CC-BY-4.0 / Apache 2.0",
            sourceRepo = "github.com/kyutai-labs/pocket-tts • huggingface.co/kyutai/tts-voices",
            rolePt = "Arquitetura flow/LM leve para clonagem zero-shot real em CPU com áudio de referência e vozes como Rafael."
        ),
        NeuralModelCreatorCredit(
            id = "pocket_tts_multilang",
            projectName = "Pocket TTS Multi-Lingual Sherpa-ONNX",
            authors = "haex-space & Colaboradores Open Source",
            license = "Apache 2.0 / CC-BY-4.0",
            sourceRepo = "huggingface.co/haex-space/pocket-tts-sherpa-onnx",
            rolePt = "Conversões e modelos Pocket TTS multilíngues em ONNX para português, espanhol, francês, italiano e alemão."
        ),
        NeuralModelCreatorCredit(
            id = "piper_vits",
            projectName = "Piper VITS Open Voices",
            authors = "Michael Hansen (Rhasspy / OHF-Voice) & Comunidade Open Voices",
            license = "MIT",
            sourceRepo = "github.com/OHF-Voice/piper1-gpl • rhasspy/piper-voices",
            rolePt = "Modelos VITS dedicados por idioma (PT-BR, PT-PT, EN, ES, FR, DE e mais 20 línguas)."
        ),
        NeuralModelCreatorCredit(
            id = "parler_tts",
            projectName = "Parler-TTS",
            authors = "Hugging Face — Yoach Lacombe, Sanchit Gandhi & Colaboradores",
            license = "Apache 2.0",
            sourceRepo = "github.com/huggingface/parler-tts",
            rolePt = "Referência de prosódia literária e estilos expressivos de narração."
        ),
        NeuralModelCreatorCredit(
            id = "sherpa_onnx",
            projectName = "Sherpa-ONNX & eSpeak-NG",
            authors = "Next-gen Kaldi (k2-fsa / Fangjun Kuang) • Jonathan Duddington & Reece H. Dunn",
            license = "Apache 2.0 / GPL-3.0",
            sourceRepo = "github.com/k2-fsa/sherpa-onnx • github.com/espeak-ng/espeak-ng",
            rolePt = "Motor C++ nativo com frontend G2P eSpeak-NG oficial, dicionários Misaki e ONNX Runtime."
        ),
        NeuralModelCreatorCredit(
            id = "phonon_tts",
            projectName = "Phonon On-Device TTS (Gradium)",
            authors = "Gradium AI & Colaboradores (runtime xn-ptts)",
            license = "Código MIT/Apache-2.0 • Modelo EN Apache-2.0 • Modelos 40m CC BY-NC 4.0",
            sourceRepo = "github.com/gradium-ai/xn-ptts • huggingface.co/gradium/phonon-40m-multilingual • huggingface.co/gradium/phonon-voices",
            rolePt = "Motor neural leve e rápido em CPU com vozes oficiais em 15 idiomas (Phonon 31m EN, Phonon 40m por idioma e config/tokenizador Phonon 40m Multilíngue)."
        ),
        NeuralModelCreatorCredit(
            id = "kitten_tts",
            projectName = "Kitten TTS 2 Nano (KittenML)",
            authors = "KittenML & Colaboradores",
            license = "Apache 2.0",
            sourceRepo = "github.com/KittenML/KittenTTS • huggingface.co/KittenML/kitten-tts-2-nano",
            rolePt = "Modelos neurais leves de 17M parâmetros com 37 vozes em 8 idiomas (4 vozes em português do Brasil)."
        ),
        NeuralModelCreatorCredit(
            id = "onnx_runtime",
            projectName = "ONNX Runtime Mobile",
            authors = "Microsoft Corporation & Colaboradores ONNX",
            license = "MIT",
            sourceRepo = "onnxruntime.ai",
            rolePt = "Execução neural INT8 100% offline no processador ARM do dispositivo."
        )
    )

    private val KOKORO_ORIGINAL_VOICES: List<NeuralVoicePreset> = listOf(
        // ==================== KOKORO-82M MULTI-LANG v1.0 (IDs oficiais 0..52) ====================
        // Português Brasil (pt-br)
        NeuralVoicePreset("kokoro:pf_dora", "Dora (Kokoro PT-BR)", NeuralTtsFamily.KOKORO, "pt-BR", "Português (Brasil)", "Feminina", "Timbre feminino claro e natural para livros", kokoroSpeakerKey = "pf_dora", kokoroSid = 42, kokoroLang = "pt-br", estimatedMb = 1),
        NeuralVoicePreset("kokoro:pm_alex", "Alex (Kokoro PT-BR)", NeuralTtsFamily.KOKORO, "pt-BR", "Português (Brasil)", "Masculina", "Voz masculina firme e equilibrada", kokoroSpeakerKey = "pm_alex", kokoroSid = 43, kokoroLang = "pt-br", estimatedMb = 1),
        NeuralVoicePreset("kokoro:pm_santa", "Santa (Kokoro PT-BR)", NeuralTtsFamily.KOKORO, "pt-BR", "Português (Brasil)", "Masculina", "Grave e envolvente para narração longa", kokoroSpeakerKey = "pm_santa", kokoroSid = 44, kokoroLang = "pt-br", estimatedMb = 1),

        // Inglês EUA (en-us)
        NeuralVoicePreset("kokoro:af_heart", "Heart (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Principal de altíssima naturalidade", kokoroSpeakerKey = "af_heart", kokoroSid = 3, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_bella", "Bella (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Suave para ficção e romance", kokoroSpeakerKey = "af_bella", kokoroSid = 2, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_nicole", "Nicole (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Sussurro intimista ASMR", kokoroSpeakerKey = "af_nicole", kokoroSid = 6, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_sarah", "Sarah (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Clara para não-ficção", kokoroSpeakerKey = "af_sarah", kokoroSid = 9, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_sky", "Sky (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Jovem e vibrante", kokoroSpeakerKey = "af_sky", kokoroSid = 10, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_nova", "Nova (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Expressiva e moderna", kokoroSpeakerKey = "af_nova", kokoroSid = 7, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_aoede", "Aoede (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Musa literária", kokoroSpeakerKey = "af_aoede", kokoroSid = 1, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_adam", "Adam (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Narrador clássico profundo", kokoroSpeakerKey = "am_adam", kokoroSid = 11, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_michael", "Michael (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Quente e conversacional", kokoroSpeakerKey = "am_michael", kokoroSid = 16, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_fenrir", "Fenrir (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Dramática para fantasia", kokoroSpeakerKey = "am_fenrir", kokoroSid = 14, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_onyx", "Onyx (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Ressonância grave", kokoroSpeakerKey = "am_onyx", kokoroSid = 17, kokoroLang = "en-us", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_puck", "Puck (Kokoro EN-US)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Dinâmica para diálogos", kokoroSpeakerKey = "am_puck", kokoroSid = 18, kokoroLang = "en-us", estimatedMb = 1),

        // Inglês UK (en-gb)
        NeuralVoicePreset("kokoro:bf_emma", "Emma (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Britânica refinada", kokoroSpeakerKey = "bf_emma", kokoroSid = 21, kokoroLang = "en-gb", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bf_isabella", "Isabella (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Doce e literária", kokoroSpeakerKey = "bf_isabella", kokoroSid = 22, kokoroLang = "en-gb", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bf_alice", "Alice (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Articulada e calma", kokoroSpeakerKey = "bf_alice", kokoroSid = 20, kokoroLang = "en-gb", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_george", "George (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Cavalheiro britânico", kokoroSpeakerKey = "bm_george", kokoroSid = 26, kokoroLang = "en-gb", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_lewis", "Lewis (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Séria e firme", kokoroSpeakerKey = "bm_lewis", kokoroSid = 27, kokoroLang = "en-gb", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_daniel", "Daniel (Kokoro EN-GB)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Contemporânea UK", kokoroSpeakerKey = "bm_daniel", kokoroSid = 24, kokoroLang = "en-gb", estimatedMb = 1),

        // Espanhol (es)
        NeuralVoicePreset("kokoro:ef_dora", "Dora (Kokoro ES)", NeuralTtsFamily.KOKORO, "es-ES", "Espanhol", "Feminina", "Fluente e cálida", kokoroSpeakerKey = "ef_dora", kokoroSid = 28, kokoroLang = "es", estimatedMb = 1),
        NeuralVoicePreset("kokoro:em_alex", "Alex (Kokoro ES)", NeuralTtsFamily.KOKORO, "es-ES", "Espanhol", "Masculina", "Clara para leitura longa", kokoroSpeakerKey = "em_alex", kokoroSid = 29, kokoroLang = "es", estimatedMb = 1),

        // Francês (fr)
        NeuralVoicePreset("kokoro:ff_siwis", "Siwis (Kokoro FR)", NeuralTtsFamily.KOKORO, "fr-FR", "Francês", "Feminina", "Francesa natural e suave", kokoroSpeakerKey = "ff_siwis", kokoroSid = 30, kokoroLang = "fr", estimatedMb = 1),

        // Italiano (it)
        NeuralVoicePreset("kokoro:if_sara", "Sara (Kokoro IT)", NeuralTtsFamily.KOKORO, "it-IT", "Italiano", "Feminina", "Melódica italiana", kokoroSpeakerKey = "if_sara", kokoroSid = 35, kokoroLang = "it", estimatedMb = 1),
        NeuralVoicePreset("kokoro:im_nicola", "Nicola (Kokoro IT)", NeuralTtsFamily.KOKORO, "it-IT", "Italiano", "Masculina", "Expressiva italiana", kokoroSpeakerKey = "im_nicola", kokoroSid = 36, kokoroLang = "it", estimatedMb = 1),

        // Japonês (ja)
        NeuralVoicePreset("kokoro:jf_alpha", "Alpha (Kokoro JA)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Feminina", "Clara para light novels", kokoroSpeakerKey = "jf_alpha", kokoroSid = 37, kokoroLang = "ja", estimatedMb = 1),
        NeuralVoicePreset("kokoro:jf_gongitsune", "Gongitsune (Kokoro JA)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Feminina", "Contação de histórias", kokoroSpeakerKey = "jf_gongitsune", kokoroSid = 38, kokoroLang = "ja", estimatedMb = 1),
        NeuralVoicePreset("kokoro:jm_kumo", "Kumo (Kokoro JA)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Masculina", "Serena japonesa", kokoroSpeakerKey = "jm_kumo", kokoroSid = 41, kokoroLang = "ja", estimatedMb = 1),

        // Chinês Mandarim (zh)
        NeuralVoicePreset("kokoro:zf_xiaobei", "Xiaobei (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Feminina", "Mandarim vívida", kokoroSpeakerKey = "zf_xiaobei", kokoroSid = 45, kokoroLang = "zh", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zf_xiaoxiao", "Xiaoxiao (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Feminina", "Suave e moderna", kokoroSpeakerKey = "zf_xiaoxiao", kokoroSid = 47, kokoroLang = "zh", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zm_yunjian", "Yunjian (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Masculina", "Narrativa épica", kokoroSpeakerKey = "zm_yunjian", kokoroSid = 49, kokoroLang = "zh", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zm_yunxi", "Yunxi (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Masculina", "Jovem e nítida", kokoroSpeakerKey = "zm_yunxi", kokoroSid = 50, kokoroLang = "zh", estimatedMb = 1),

        // Hindi (hi)
        NeuralVoicePreset("kokoro:hf_alpha", "Alpha (Kokoro HI)", NeuralTtsFamily.KOKORO, "hi-IN", "Hindi", "Feminina", "Hindi clara", kokoroSpeakerKey = "hf_alpha", kokoroSid = 31, kokoroLang = "hi", estimatedMb = 1),
        NeuralVoicePreset("kokoro:hm_omega", "Omega (Kokoro HI)", NeuralTtsFamily.KOKORO, "hi-IN", "Hindi", "Masculina", "Hindi firme", kokoroSpeakerKey = "hm_omega", kokoroSid = 33, kokoroLang = "hi", estimatedMb = 1),

        // ==================== PARLER / PIPER VITS OPEN VOICES (Pacotes .tar.bz2 oficiais k2-fsa) ====================
        NeuralVoicePreset("parler:pt_br_faber", "Faber (Piper VITS PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Narrativa VITS brasileira fluida e equilibrada", piperArchiveName = "vits-piper-pt_BR-faber-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:pt_br_cadu", "Cadu (Piper VITS PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Timbre brasileiro encorpado", piperArchiveName = "vits-piper-pt_BR-cadu-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:pt_br_edresson", "Edresson (Piper VITS PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Leve e rápida para leitura longa", piperArchiveName = "vits-piper-pt_BR-edresson-low-int8.tar.bz2", estimatedMb = 30),
        NeuralVoicePreset("parler:pt_br_storyteller", "Dii Alta Definição (Piper PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Feminina", "Alta definição dedicada PT-BR para romances", piperArchiveName = "vits-piper-pt_BR-dii-high-int8.tar.bz2", estimatedMb = 95),
        NeuralVoicePreset("parler:pt_br_miro", "Miro Alta Definição (Piper PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Voz masculina expressiva de alta fidelidade", piperArchiveName = "vits-piper-pt_BR-miro-high-int8.tar.bz2", estimatedMb = 95),
        NeuralVoicePreset("parler:pt_pt_tugao", "Tugão (Piper VITS PT-PT)", NeuralTtsFamily.PARLER, "pt-PT", "Português (Portugal)", "Masculina", "Sotaque europeu autêntico", piperArchiveName = "vits-piper-pt_PT-tugao-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:pt_pt_dii", "Dii Alta Definição (Piper PT-PT)", NeuralTtsFamily.PARLER, "pt-PT", "Português (Portugal)", "Feminina", "Sotaque europeu feminino de alta definição", piperArchiveName = "vits-piper-pt_PT-dii-high-int8.tar.bz2", estimatedMb = 95),

        NeuralVoicePreset("parler:en_us_lessac", "Lessac (Piper EN-US)", NeuralTtsFamily.PARLER, "en-US", "Inglês (EUA)", "Feminina", "Alta expressividade de audiolivro", piperArchiveName = "vits-piper-en_US-lessac-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:en_us_ryan", "Ryan (Piper EN-US)", NeuralTtsFamily.PARLER, "en-US", "Inglês (EUA)", "Masculina", "Grave e nítida", piperArchiveName = "vits-piper-en_US-ryan-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:en_gb_alba", "Alba (Piper EN-GB)", NeuralTtsFamily.PARLER, "en-GB", "Inglês (Reino Unido)", "Feminina", "Escocesa/britânica expressiva", piperArchiveName = "vits-piper-en_GB-alba-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:es_es_davefx", "DaveFX (Piper ES-ES)", NeuralTtsFamily.PARLER, "es-ES", "Espanhol (Espanha)", "Masculina", "Castelhano natural", piperArchiveName = "vits-piper-es_ES-davefx-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:es_mx_ald", "Ald (Piper ES-MX)", NeuralTtsFamily.PARLER, "es-MX", "Espanhol (México)", "Masculina", "Latino-americana fluida", piperArchiveName = "vits-piper-es_MX-ald-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:es_ar_daniela", "Daniela (Piper ES-AR)", NeuralTtsFamily.PARLER, "es-AR", "Espanhol (Argentina)", "Feminina", "Portenha expressiva", piperArchiveName = "vits-piper-es_AR-daniela-high-int8.tar.bz2", estimatedMb = 95),
        NeuralVoicePreset("parler:fr_fr_siwis", "Siwis (Piper FR)", NeuralTtsFamily.PARLER, "fr-FR", "Francês", "Feminina", "Francesa literária", piperArchiveName = "vits-piper-fr_FR-siwis-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:de_de_thorsten", "Thorsten (Piper DE)", NeuralTtsFamily.PARLER, "de-DE", "Alemão", "Masculina", "Alemã padrão nítida", piperArchiveName = "vits-piper-de_DE-thorsten-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:de_de_kerstin", "Kerstin (Piper DE)", NeuralTtsFamily.PARLER, "de-DE", "Alemão", "Feminina", "Alemã suave", piperArchiveName = "vits-piper-de_DE-kerstin-low-int8.tar.bz2", estimatedMb = 30),
        NeuralVoicePreset("parler:it_it_paola", "Paola (Piper IT)", NeuralTtsFamily.PARLER, "it-IT", "Italiano", "Feminina", "Italiana clara", piperArchiveName = "vits-piper-it_IT-paola-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:nl_nl_mls", "Miro (Piper NL)", NeuralTtsFamily.PARLER, "nl-NL", "Holandês", "Feminina", "Neerlandesa de alta fidelidade", piperArchiveName = "vits-piper-nl_NL-miro-high-int8.tar.bz2", estimatedMb = 95),
        NeuralVoicePreset("parler:pl_pl_gosia", "Gosia (Piper PL)", NeuralTtsFamily.PARLER, "pl-PL", "Polonês", "Feminina", "Polonesa nítida", piperArchiveName = "vits-piper-pl_PL-gosia-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:ru_ru_irina", "Irina (Piper RU)", NeuralTtsFamily.PARLER, "ru-RU", "Russo", "Feminina", "Russa natural", piperArchiveName = "vits-piper-ru_RU-irina-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:uk_ua_lada", "Lada (Piper UK)", NeuralTtsFamily.PARLER, "uk-UA", "Ucraniano", "Feminina", "Ucraniana fluida", piperArchiveName = "vits-piper-uk_UA-lada-x_low-int8.tar.bz2", estimatedMb = 30),
        NeuralVoicePreset("parler:tr_tr_dfki", "DFKI (Piper TR)", NeuralTtsFamily.PARLER, "tr-TR", "Turco", "Masculina", "Turca clara", piperArchiveName = "vits-piper-tr_TR-dfki-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:vi_vn_vais1000", "Vais1000 (Piper VI)", NeuralTtsFamily.PARLER, "vi-VN", "Vietnamita", "Feminina", "Vietnamita tonal", piperArchiveName = "vits-piper-vi_VN-vais1000-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:ar_jo_kareem", "Kareem (Piper AR)", NeuralTtsFamily.PARLER, "ar-JO", "Árabe", "Masculina", "Árabe clássico claro", piperArchiveName = "vits-piper-ar_JO-kareem-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:zh_cn_huayan", "Xiao Ya (Piper ZH)", NeuralTtsFamily.PARLER, "zh-CN", "Chinês (Mandarim)", "Feminina", "Mandarim claro", piperArchiveName = "vits-piper-zh_CN-xiao_ya-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:sv_se_nst", "NST (Piper SV)", NeuralTtsFamily.PARLER, "sv-SE", "Sueco", "Masculina", "Sueca natural", piperArchiveName = "vits-piper-sv_SE-nst-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:no_no_talesyntese", "Talesyntese (Piper NO)", NeuralTtsFamily.PARLER, "no-NO", "Norueguês", "Masculina", "Norueguesa nítida", piperArchiveName = "vits-piper-no_NO-talesyntese-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:da_dk_talesyntese", "Talesyntese (Piper DA)", NeuralTtsFamily.PARLER, "da-DK", "Dinamarquês", "Masculina", "Dinamarquesa nítida", piperArchiveName = "vits-piper-da_DK-talesyntese-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:fi_fi_harri", "Harri (Piper FI)", NeuralTtsFamily.PARLER, "fi-FI", "Finlandês", "Masculina", "Finlandesa clara", piperArchiveName = "vits-piper-fi_FI-harri-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:cs_cz_jirka", "Jirka (Piper CS)", NeuralTtsFamily.PARLER, "cs-CZ", "Tcheco", "Masculina", "Tcheca natural", piperArchiveName = "vits-piper-cs_CZ-jirka-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:ro_ro_mihai", "Mihai (Piper RO)", NeuralTtsFamily.PARLER, "ro-RO", "Romeno", "Masculina", "Romena clara", piperArchiveName = "vits-piper-ro_RO-mihai-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:el_gr_rapunzelina", "Rapunzelina (Piper EL)", NeuralTtsFamily.PARLER, "el-GR", "Grego", "Feminina", "Grega natural", piperArchiveName = "vits-piper-el_GR-rapunzelina-low-int8.tar.bz2", estimatedMb = 30),
        NeuralVoicePreset("parler:ca_es_upc_ona", "Ona (Piper CA)", NeuralTtsFamily.PARLER, "ca-ES", "Catalão", "Feminina", "Catalã expressiva", piperArchiveName = "vits-piper-ca_ES-upc_ona-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:hu_hu_anna", "Anna (Piper HU)", NeuralTtsFamily.PARLER, "hu-HU", "Húngaro", "Feminina", "Húngara nítida", piperArchiveName = "vits-piper-hu_HU-anna-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:hi_in_pratham", "Pratham (Piper HI)", NeuralTtsFamily.PARLER, "hi-IN", "Hindi", "Masculina", "Hindi expressiva", piperArchiveName = "vits-piper-hi_IN-pratham-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:fa_ir_amir", "Amir (Piper FA)", NeuralTtsFamily.PARLER, "fa-IR", "Persa", "Masculina", "Persa clara", piperArchiveName = "vits-piper-fa_IR-amir-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:sw_cd_lanfrica", "Lanfrica (Piper SW)", NeuralTtsFamily.PARLER, "sw-CD", "Suaíli", "Masculina", "Suaíli africana", piperArchiveName = "vits-piper-sw_CD-lanfrica-medium-int8.tar.bz2", estimatedMb = 64),
        NeuralVoicePreset("parler:cy_gb_gwryw_gogleddol", "Gogleddol (Piper CY)", NeuralTtsFamily.PARLER, "cy-GB", "Galês", "Masculina", "Galesa tradicional", piperArchiveName = "vits-piper-cy_GB-gwryw_gogleddol-medium-int8.tar.bz2", estimatedMb = 64),

        // ==================== KYUTAI POCKET TTS (Prompts oficiais kyutai/tts-voices, zero-shot real) ====================
        NeuralVoicePreset("pocket:rafael", "Pocket Rafael (Kyutai PT-BR)", NeuralTtsFamily.POCKET, "pt-BR", "Português (Brasil)", "Masculina", "Voz brasileira oficial Rafael • fluxo contínuo em CPU e clonagem zero-shot", pocketPromptPath = "rafael.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:alba_casual", "Pocket Alba Casual (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Prompt oficial Alba casual • fluxo contínuo em CPU", pocketPromptPath = "alba-mackenna/casual.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:alba_announcer", "Pocket Alba Narradora (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Prompt oficial Alba locução • articulada para audiobooks", pocketPromptPath = "alba-mackenna/announcer.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:vctk_p225", "Pocket Clara VCTK (Kyutai UK)", NeuralTtsFamily.POCKET, "en-GB", "Inglês (Reino Unido)", "Feminina", "Prompt VCTK p225 realçado • britânica nítida", pocketPromptPath = "vctk/p225_023_enhanced.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:vctk_p226", "Pocket Arthur VCTK (Kyutai UK)", NeuralTtsFamily.POCKET, "en-GB", "Inglês (Reino Unido)", "Masculina", "Prompt VCTK p226 realçado • timbre masculino sereno", pocketPromptPath = "vctk/p226_023_enhanced.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:bill_boerst", "Pocket Bill (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Masculina", "Prompt Voice-Zero Bill • narrador maduro", pocketPromptPath = "voice-zero/bill_boerst.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:caro_davy", "Pocket Caro (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Prompt Voice-Zero Caro • calorosa e fluida", pocketPromptPath = "voice-zero/caro_davy.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:peter_yearsley", "Pocket Peter (Kyutai UK)", NeuralTtsFamily.POCKET, "en-GB", "Inglês (Reino Unido)", "Masculina", "Prompt Voice-Zero Peter • dicção clássica", pocketPromptPath = "voice-zero/peter_yearsley.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:expresso_f", "Pocket Expresso Feminina (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Prompt Expresso conversacional feminino", pocketPromptPath = "expresso/ex01-ex02_default_001_channel1_168s.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:expresso_m", "Pocket Expresso Masculina (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Masculina", "Prompt Expresso conversacional masculino", pocketPromptPath = "expresso/ex01-ex02_default_001_channel2_198s.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:default_voice", "Pocket Bria Padrão (Kyutai)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Voz padrão Unmute/Bria da Kyutai Labs", pocketPromptPath = "unmute-prod-website/default_voice.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:estelle", "Pocket Estelle (Kyutai FR)", NeuralTtsFamily.POCKET, "fr-FR", "Francês", "Feminina", "Voz francesa oficial Estelle da Kyutai Labs", pocketPromptPath = "estelle.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:giovanni", "Pocket Giovanni (Kyutai IT)", NeuralTtsFamily.POCKET, "it-IT", "Italiano", "Masculina", "Voz italiana oficial Giovanni da Kyutai Labs", pocketPromptPath = "giovanni.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:lola", "Pocket Lola (Kyutai ES)", NeuralTtsFamily.POCKET, "es-ES", "Espanhol", "Feminina", "Voz espanhola oficial Lola da Kyutai Labs", pocketPromptPath = "lola.wav", estimatedMb = 1, supportsZeroShotClone = true),
        NeuralVoicePreset("pocket:juergen", "Pocket Juergen (Kyutai DE)", NeuralTtsFamily.POCKET, "de-DE", "Alemão", "Masculina", "Voz alemã oficial Juergen da Kyutai Labs", pocketPromptPath = "juergen.wav", estimatedMb = 1, supportsZeroShotClone = true)
    )

    // ==================== PHONON (Gradium on-device, catálogo gradium/phonon-voices) ====================
    private val PHONON_VOICES: List<NeuralVoicePreset> = listOf(
        NeuralVoicePreset("phonon:en_zoey", "Zoey (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Zoey", phononVoiceFile = "voices/NbpkqMVS3CJeq2j8.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_juniper", "Juniper (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Juniper", phononVoiceFile = "voices/NIWIOv5vTi5eRMj8.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_everly", "Everly (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Everly", phononVoiceFile = "voices/vjFyp2BcCyTlUmYb.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_harper", "Harper (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Harper", phononVoiceFile = "voices/4SZHfMpw-p46Ywgs.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_hadley", "Hadley (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Hadley", phononVoiceFile = "voices/bXwrkHhURL1VFJdG.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_delia", "Delia (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Delia", phononVoiceFile = "voices/nGzMHMPAWGaJFHOo.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_easton", "Easton (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Easton", phononVoiceFile = "voices/LMDIYE0Oa377Qh6Z.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_micah", "Micah (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Micah", phononVoiceFile = "voices/40QrMVgAxFiUnP9f.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_trevor", "Trevor (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Trevor", phononVoiceFile = "voices/0zLApsZfVLLNaEGl.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_russell", "Russell (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Russell", phononVoiceFile = "voices/_6Aslh2DxfmnRLmP.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_preston", "Preston (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Preston", phononVoiceFile = "voices/qIxlZ7Ei8KvWlyQH.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_miles", "Miles (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Miles", phononVoiceFile = "voices/d9XCyhjo4JhkHF1d.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_sterling", "Sterling (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Masculina", "Voz neural Phonon (EN-US) • masculina", phononVoiceName = "Sterling", phononVoiceFile = "voices/6MFfc37kq0sBjBjy.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_marlowe", "Marlowe (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Marlowe", phononVoiceFile = "voices/Bla6SbVMczYnOhfK.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_brooklyn", "Brooklyn (Phonon EN-US)", NeuralTtsFamily.PHONON, "en-us", "Inglês", "Feminina", "Voz neural Phonon (EN-US) • feminina", phononVoiceName = "Brooklyn", phononVoiceFile = "voices/D6COLz20Hw7uh3UK.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_maeve", "Maeve (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Maeve", phononVoiceFile = "voices/6PWnV0Nq4wu7RVBT.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_freya", "Freya (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Freya", phononVoiceFile = "voices/GgfEkEJtxZR7gnpy.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_pippa", "Pippa (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Pippa", phononVoiceFile = "voices/uem82D50GRv2Dwma.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_elodie_rose", "Elodie-Rose (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Elodie-Rose", phononVoiceFile = "voices/y9bQqIDnyxwqK01t.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_imogen", "Imogen (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Imogen", phononVoiceFile = "voices/gDT1nz7Ie36ZhL-C.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_lottie", "Lottie (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Lottie", phononVoiceFile = "voices/m9MxpY6IUGXtWp76.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_alfie", "Alfie (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Alfie", phononVoiceFile = "voices/X6NceqF285Gr04gb.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_hugh", "Hugh (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Hugh", phononVoiceFile = "voices/YyKcxPG7iIgS3jsK.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_edwin", "Edwin (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Edwin", phononVoiceFile = "voices/zUCxzrOrugTSis03.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_spencer", "Spencer (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Spencer", phononVoiceFile = "voices/JOW0vchyswkQUMDS.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_toby", "Toby (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Toby", phononVoiceFile = "voices/dME3IWyZBvmh1n1q.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_teddy", "Teddy (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Teddy", phononVoiceFile = "voices/Zn7g6NxLqXlJb7Qi.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:es_noa", "Noa (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Noa", phononVoiceFile = "voices/b6FvJAiokjdqIti4.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_lucia_sol", "Lucía-Sol (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Lucía-Sol", phononVoiceFile = "voices/3p0eIGbkmny71GlA.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_candela", "Candela (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Candela", phononVoiceFile = "voices/c9wqBDmQiBie5q6Y.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_celia", "Celia (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Celia", phononVoiceFile = "voices/rmLBOdHrfkFym9MM.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_alba", "Alba (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Alba", phononVoiceFile = "voices/u2UscyAnHilpiwmf.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_alicia", "Alicia (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Alicia", phononVoiceFile = "voices/4701YgRXjkBcg6sL.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_marcos", "Marcos (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Marcos", phononVoiceFile = "voices/jvPx8j8zLGQ3utZz.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_borja", "Borja (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Borja", phononVoiceFile = "voices/tIjCgP8v3RY8UpgM.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_iker", "Iker (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Iker", phononVoiceFile = "voices/t-_TS1e-0GzDAX02.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_nuno", "Nuno (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Nuno", phononVoiceFile = "voices/fghJGlv90qu8OJ36.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_izan", "Izan (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Izan", phononVoiceFile = "voices/Ejb29qHnSOK0cIHY.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_guillermo", "Guillermo (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Masculina", "Voz neural Phonon (ES-ES) • masculina", phononVoiceName = "Guillermo", phononVoiceFile = "voices/FaLVVqpFQcDOtq45.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_rebeca", "Rebeca (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Rebeca", phononVoiceFile = "voices/Sx8m6WdXBG06zwZT.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_regina", "Regina (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Regina", phononVoiceFile = "voices/s58clrg2fe0MO7Y-.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_danae", "Danae (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Danae", phononVoiceFile = "voices/evfxKSxpDIhmsNoq.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_azucena", "Azucena (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Azucena", phononVoiceFile = "voices/KJpIQlbYrZPA4aLq.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_jimena", "Jimena (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Jimena", phononVoiceFile = "voices/qG5BXOJYrKEnXLIX.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_ximena", "Ximena (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Feminina", "Voz neural Phonon (ES-MX) • feminina", phononVoiceName = "Ximena", phononVoiceFile = "voices/VDwnGxAo68C8U8vC.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_lalo", "Lalo (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Lalo", phononVoiceFile = "voices/F05gqkzX7WhKVpSL.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_aldo", "Aldo (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Aldo", phononVoiceFile = "voices/ax7dW1XB0eiMfHgO.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_yael", "Yael (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Yael", phononVoiceFile = "voices/ALczEazoF4n6PmGl.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_ulises", "Ulises (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Ulises", phononVoiceFile = "voices/G5HLUsQd659UtRe7.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_leonel", "Leonel (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Leonel", phononVoiceFile = "voices/BkuASiOJRrJEB5qA.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_nico", "Nico (Phonon ES-MX)", NeuralTtsFamily.PHONON, "es-mx", "Espanhol", "Masculina", "Voz neural Phonon (ES-MX) • masculina", phononVoiceName = "Nico", phononVoiceFile = "voices/PwgPEaweQILZdGc4.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_nele", "Nele (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Nele", phononVoiceFile = "voices/2A2fFf8SkDEJ8nzx.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_jette", "Jette (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Jette", phononVoiceFile = "voices/4Mn9VfG2wsLLEzi5.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_annika", "Annika (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Annika", phononVoiceFile = "voices/p6Uutkyi3j2iNAUu.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_jule", "Jule (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Jule", phononVoiceFile = "voices/MxhgvuHuUER7qjmL.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_lotta", "Lotta (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Lotta", phononVoiceFile = "voices/MOrDPn052KUlnKXk.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_josefine", "Josefine (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Josefine", phononVoiceFile = "voices/yadpmqsHVrYC0NJp.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_anton", "Anton (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Anton", phononVoiceFile = "voices/3ZKKapPOvuWFcw9f.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_mirko", "Mirko (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Mirko", phononVoiceFile = "voices/Xn9xDzqSSr4xGTNg.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_mats", "Mats (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Mats", phononVoiceFile = "voices/Kf5m22mROozoMWj3.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_henrik", "Henrik (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Henrik", phononVoiceFile = "voices/yyS1KYWs6mXoEw7D.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_leon", "Leon (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Leon", phononVoiceFile = "voices/20zdyYrQPzKlCwkk.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_mika", "Mika (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Masculina", "Voz neural Phonon (DE-DE) • masculina", phononVoiceName = "Mika", phononVoiceFile = "voices/R3uU1GTAZJotUhUs.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_noemie", "Noémie (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Noémie", phononVoiceFile = "voices/FXxJ9mANRq6BCTX5.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_coralie", "Coralie (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Coralie", phononVoiceFile = "voices/ZeSg853xFACESHHI.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_tiphaine", "Tiphaine (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Tiphaine", phononVoiceFile = "voices/0fvH6XAKvA748v2v.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_maelys", "Maëlys (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Maëlys", phononVoiceFile = "voices/s048cR1l2Jmu4k3B.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_orianne", "Orianne (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Orianne", phononVoiceFile = "voices/TUk4X11S6UytB3G6.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_solene", "Solène (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Solène", phononVoiceFile = "voices/YhIHaAfQ0cQPDV9R.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_augustin", "Augustin (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Augustin", phononVoiceFile = "voices/Tek4tJXiX6_yvXq7.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_arnaud", "Arnaud (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Arnaud", phononVoiceFile = "voices/aXMVwiUhITMrwPzd.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_jules", "Jules (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Jules", phononVoiceFile = "voices/YKeBw3OV1RgpdhLh.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_baptiste", "Baptiste (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Baptiste", phononVoiceFile = "voices/rqqeErpASHVQXHDd.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_lucien", "Lucien (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Lucien", phononVoiceFile = "voices/LIv4NaG8ay4Mhqtd.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_marius", "Marius (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Masculina", "Voz neural Phonon (FR-FR) • masculina", phononVoiceName = "Marius", phononVoiceFile = "voices/biuhvu17TxVKOcyy.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_manuela_lu", "Manuela-Lu (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Manuela-Lu", phononVoiceFile = "voices/KgC2Nqnjj48NUiyV.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_isadora", "Isadora (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Isadora", phononVoiceFile = "voices/CtNvKUUMrx1h56ih.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_debora", "Débora (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Débora", phononVoiceFile = "voices/K8mj96kYHMy8q3Hb.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_rafaela", "Rafaela (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Rafaela", phononVoiceFile = "voices/6k6cRt7QJfm5ChrH.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_clarice", "Clarice (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Clarice", phononVoiceFile = "voices/sGCMzFIA53ppIngM.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_flavia", "Flávia (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Feminina", "Voz neural Phonon (PT-BR) • feminina", phononVoiceName = "Flávia", phononVoiceFile = "voices/gOc90Rjmv5CobHCj.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_davi", "Davi (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Davi", phononVoiceFile = "voices/NuUr_x5V90hSHzCJ.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_igor", "Igor (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Igor", phononVoiceFile = "voices/l7520SIXi14iEamd.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_kaua", "Kauã (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Kauã", phononVoiceFile = "voices/6HftnVU1XqVBJS8t.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_vitor", "Vitor (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Vitor", phononVoiceFile = "voices/mWgyMRkFED70QxQv.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_otavio", "Otávio (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Otávio", phononVoiceFile = "voices/JYtmeaysoaR0Wybf.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:pt_marcelo", "Marcelo (Phonon PT-BR)", NeuralTtsFamily.PHONON, "pt-br", "Português (Brasil)", "Masculina", "Voz neural Phonon (PT-BR) • masculina", phononVoiceName = "Marcelo", phononVoiceFile = "voices/qDeAnE4L4bk0BRz1.safetensors", phononModelLang = "pt", estimatedMb = 75),
        NeuralVoicePreset("phonon:en_bryony", "Bryony (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Bryony", phononVoiceFile = "voices/gfP44RlHwr2kEwk7.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_reuben", "Reuben (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Masculina", "Voz neural Phonon (EN-GB) • masculina", phononVoiceName = "Reuben", phononVoiceFile = "voices/CF0NgaMwHMMrHZn0.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:en_tilly", "Tilly (Phonon EN-GB)", NeuralTtsFamily.PHONON, "en-gb", "Inglês", "Feminina", "Voz neural Phonon (EN-GB) • feminina", phononVoiceName = "Tilly", phononVoiceFile = "voices/4rdlkbxRv4m3UQTW.safetensors", phononModelLang = "en", estimatedMb = 65),
        NeuralVoicePreset("phonon:fr_ninon", "Ninon (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Ninon", phononVoiceFile = "voices/qtPlUYAZ4EJDuWMm.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:es_nerea", "Nerea (Phonon ES-ES)", NeuralTtsFamily.PHONON, "es-es", "Espanhol", "Feminina", "Voz neural Phonon (ES-ES) • feminina", phononVoiceName = "Nerea", phononVoiceFile = "voices/EQcQFGkYfMn5YJgx.safetensors", phononModelLang = "es", estimatedMb = 75),
        NeuralVoicePreset("phonon:de_svea", "Svea (Phonon DE-DE)", NeuralTtsFamily.PHONON, "de-de", "Alemão", "Feminina", "Voz neural Phonon (DE-DE) • feminina", phononVoiceName = "Svea", phononVoiceFile = "voices/Adoh4wA9tp5QXJi9.safetensors", phononModelLang = "de", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_lilou", "Lilou (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Lilou", phononVoiceFile = "voices/4iKxBtHBRzr1YOph.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:fr_helene", "Hélène (Phonon FR-FR)", NeuralTtsFamily.PHONON, "fr-fr", "Francês", "Feminina", "Voz neural Phonon (FR-FR) • feminina", phononVoiceName = "Hélène", phononVoiceFile = "voices/Vvakv7iWZCUrBooR.safetensors", phononModelLang = "fr", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_giulia", "Giulia (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Feminina", "Voz neural Phonon (IT-IT) • feminina", phononVoiceName = "Giulia", phononVoiceFile = "voices/63hMklyfBFgOe0Im.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_martina", "Martina (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Feminina", "Voz neural Phonon (IT-IT) • feminina", phononVoiceName = "Martina", phononVoiceFile = "voices/WBWFrHMTL955tQO7.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_francesca", "Francesca (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Feminina", "Voz neural Phonon (IT-IT) • feminina", phononVoiceName = "Francesca", phononVoiceFile = "voices/1QupXFbRKqU8ni74.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_luca", "Luca (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Masculina", "Voz neural Phonon (IT-IT) • masculina", phononVoiceName = "Luca", phononVoiceFile = "voices/BxI28qurKTzagdm8.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_matteo", "Matteo (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Masculina", "Voz neural Phonon (IT-IT) • masculina", phononVoiceName = "Matteo", phononVoiceFile = "voices/7P5WbpIP4WLo1Py8.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:it_corrado", "Corrado (Phonon IT-IT)", NeuralTtsFamily.PHONON, "it-it", "Italiano", "Masculina", "Voz neural Phonon (IT-IT) • masculina", phononVoiceName = "Corrado", phononVoiceFile = "voices/G6wDuPnpBxf1NQIz.safetensors", phononModelLang = "it", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_asma", "Asma (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Feminina", "Voz neural Phonon (AR) • feminina", phononVoiceName = "Asma", phononVoiceFile = "voices/RX79B6PN2qWr6sGA.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_zainab", "Zainab (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Feminina", "Voz neural Phonon (AR) • feminina", phononVoiceName = "Zainab", phononVoiceFile = "voices/PUoFLcuDs7uLLVcB.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_tala", "Tala (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Feminina", "Voz neural Phonon (AR) • feminina", phononVoiceName = "Tala", phononVoiceFile = "voices/ZNlfF1JSkEzvVvzA.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_ammar", "Ammar (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Masculina", "Voz neural Phonon (AR) • masculina", phononVoiceName = "Ammar", phononVoiceFile = "voices/tXOcU3EZ6Iigoooy.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_bilal", "Bilal (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Masculina", "Voz neural Phonon (AR) • masculina", phononVoiceName = "Bilal", phononVoiceFile = "voices/mEJ34ERFCMzvH7hM.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:ar_suhaib", "Suhaib (Phonon AR)", NeuralTtsFamily.PHONON, "ar", "Árabe", "Masculina", "Voz neural Phonon (AR) • masculina", phononVoiceName = "Suhaib", phononVoiceFile = "voices/wqZDmYnNtlsuBaDn.safetensors", phononModelLang = "ar", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_neha", "Neha (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Feminina", "Voz neural Phonon (HI-IN) • feminina", phononVoiceName = "Neha", phononVoiceFile = "voices/SQgpIzX5a9SGAWKG.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_priya", "Priya (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Feminina", "Voz neural Phonon (HI-IN) • feminina", phononVoiceName = "Priya", phononVoiceFile = "voices/jFWJL3QSYTW93PXP.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_shreya", "Shreya (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Feminina", "Voz neural Phonon (HI-IN) • feminina", phononVoiceName = "Shreya", phononVoiceFile = "voices/kZLaGesrIKfpKwyV.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_siddharth", "Siddharth (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Masculina", "Voz neural Phonon (HI-IN) • masculina", phononVoiceName = "Siddharth", phononVoiceFile = "voices/Rvx7upiOiOQ1q1mC.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_aditya", "Aditya (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Masculina", "Voz neural Phonon (HI-IN) • masculina", phononVoiceName = "Aditya", phononVoiceFile = "voices/jVVCNYgum8HHwQ3e.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:hi_rahul", "Rahul (Phonon HI-IN)", NeuralTtsFamily.PHONON, "hi-in", "Hindi", "Masculina", "Voz neural Phonon (HI-IN) • masculina", phononVoiceName = "Rahul", phononVoiceFile = "voices/PvPzJDkSRwW4LuQK.safetensors", phononModelLang = "hi", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_mattias", "Mattias (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Masculina", "Voz neural Phonon (SV-SE) • masculina", phononVoiceName = "Mattias", phononVoiceFile = "voices/PiP1wSh70Cudzh8r.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_gustav", "Gustav (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Masculina", "Voz neural Phonon (SV-SE) • masculina", phononVoiceName = "Gustav", phononVoiceFile = "voices/Ziz51z9s7PXM52FN.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_fredrik", "Fredrik (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Masculina", "Voz neural Phonon (SV-SE) • masculina", phononVoiceName = "Fredrik", phononVoiceFile = "voices/h3eV32E3eQhK6fq7.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_yerin", "Yerin (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Feminina", "Voz neural Phonon (KO-KR) • feminina", phononVoiceName = "Yerin", phononVoiceFile = "voices/m53CDWnTOObw46D8.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_mijin", "Mijin (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Feminina", "Voz neural Phonon (KO-KR) • feminina", phononVoiceName = "Mijin", phononVoiceFile = "voices/H0WjBRkRqKpzxPh5.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_hyesun", "Hyesun (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Feminina", "Voz neural Phonon (KO-KR) • feminina", phononVoiceName = "Hyesun", phononVoiceFile = "voices/HCTEsoihszkrGi2w.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_hyunwoo", "Hyunwoo (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Masculina", "Voz neural Phonon (KO-KR) • masculina", phononVoiceName = "Hyunwoo", phononVoiceFile = "voices/6IV9sp4Tw1mEQxLL.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_jinwoo", "Jinwoo (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Masculina", "Voz neural Phonon (KO-KR) • masculina", phononVoiceName = "Jinwoo", phononVoiceFile = "voices/aQtjZAz2UFAnBlsT.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:ko_kyungmin", "Kyungmin (Phonon KO-KR)", NeuralTtsFamily.PHONON, "ko-kr", "Coreano", "Masculina", "Voz neural Phonon (KO-KR) • masculina", phononVoiceName = "Kyungmin", phononVoiceFile = "voices/QXVwBfAKlTCQJyrp.safetensors", phononModelLang = "ko", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_karolina", "Karolina (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Feminina", "Voz neural Phonon (PL-PL) • feminina", phononVoiceName = "Karolina", phononVoiceFile = "voices/AdkkAibS2NuBXIoo.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_marta", "Marta (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Feminina", "Voz neural Phonon (PL-PL) • feminina", phononVoiceName = "Marta", phononVoiceFile = "voices/wzz1LszeW9kOSsYy.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_natalia", "Natalia (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Feminina", "Voz neural Phonon (PL-PL) • feminina", phononVoiceName = "Natalia", phononVoiceFile = "voices/3cGDqxECSIwbbKst.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_pawe", "Paweł (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Masculina", "Voz neural Phonon (PL-PL) • masculina", phononVoiceName = "Paweł", phononVoiceFile = "voices/HRhovt10DHZWtLT9.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_ukasz", "Łukasz (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Masculina", "Voz neural Phonon (PL-PL) • masculina", phononVoiceName = "Łukasz", phononVoiceFile = "voices/0Pak5sD3E4uyVSpb.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:pl_micha", "Michał (Phonon PL-PL)", NeuralTtsFamily.PHONON, "pl-pl", "Polonês", "Masculina", "Voz neural Phonon (PL-PL) • masculina", phononVoiceName = "Michał", phononVoiceFile = "voices/1JsurIoznDCTSXrT.safetensors", phononModelLang = "pl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_ingrid", "Ingrid (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Feminina", "Voz neural Phonon (NL-NL) • feminina", phononVoiceName = "Ingrid", phononVoiceFile = "voices/TMGTBijOEMQhDd6x.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_eva", "Eva (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Feminina", "Voz neural Phonon (NL-NL) • feminina", phononVoiceName = "Eva", phononVoiceFile = "voices/xHb5UQPRvbzBPuhX.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_annemiek", "Annemiek (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Feminina", "Voz neural Phonon (NL-NL) • feminina", phononVoiceName = "Annemiek", phononVoiceFile = "voices/lrAO0rYsFwoBIdpH.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_thijs", "Thijs (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Masculina", "Voz neural Phonon (NL-NL) • masculina", phononVoiceName = "Thijs", phononVoiceFile = "voices/VsPYagmioRP34WvJ.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_rutger", "Rutger (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Masculina", "Voz neural Phonon (NL-NL) • masculina", phononVoiceName = "Rutger", phononVoiceFile = "voices/7PHhi7FbtTtc6KqE.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:nl_maarten", "Maarten (Phonon NL-NL)", NeuralTtsFamily.PHONON, "nl-nl", "Holandês", "Masculina", "Voz neural Phonon (NL-NL) • masculina", phononVoiceName = "Maarten", phononVoiceFile = "voices/bdMubAaVnuVJ9YoF.safetensors", phononModelLang = "nl", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_lovisa", "Lovisa (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Feminina", "Voz neural Phonon (SV-SE) • feminina", phononVoiceName = "Lovisa", phononVoiceFile = "voices/P8ikEI8UDKhWxyEN.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_maja", "Maja (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Feminina", "Voz neural Phonon (SV-SE) • feminina", phononVoiceName = "Maja", phononVoiceFile = "voices/q7ZenNgV6r3XSqGz.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:sv_saga", "Saga (Phonon SV-SE)", NeuralTtsFamily.PHONON, "sv-se", "Sueco", "Feminina", "Voz neural Phonon (SV-SE) • feminina", phononVoiceName = "Saga", phononVoiceFile = "voices/FYQOG9zCxVD3xpaD.safetensors", phononModelLang = "sv", estimatedMb = 75),
        NeuralVoicePreset("phonon:fi_emmi", "Emmi (Phonon FI-FI)", NeuralTtsFamily.PHONON, "fi-fi", "Finlandês", "Feminina", "Voz neural Phonon (FI-FI) • feminina", phononVoiceName = "Emmi", phononVoiceFile = "voices/gfk9VOQEKFfIIUez.safetensors", phononModelLang = "fi", estimatedMb = 75),
        NeuralVoicePreset("phonon:fi_aino", "Aino (Phonon FI-FI)", NeuralTtsFamily.PHONON, "fi-fi", "Finlandês", "Feminina", "Voz neural Phonon (FI-FI) • feminina", phononVoiceName = "Aino", phononVoiceFile = "voices/GaFJ6DaiBtM9Q0ur.safetensors", phononModelLang = "fi", estimatedMb = 75),
        NeuralVoicePreset("phonon:fi_sami", "Sami (Phonon FI-FI)", NeuralTtsFamily.PHONON, "fi-fi", "Finlandês", "Masculina", "Voz neural Phonon (FI-FI) • masculina", phononVoiceName = "Sami", phononVoiceFile = "voices/NdveHDEwQSnuPmlA.safetensors", phononModelLang = "fi", estimatedMb = 75),
        NeuralVoicePreset("phonon:fi_petri", "Petri (Phonon FI-FI)", NeuralTtsFamily.PHONON, "fi-fi", "Finlandês", "Masculina", "Voz neural Phonon (FI-FI) • masculina", phononVoiceName = "Petri", phononVoiceFile = "voices/FNNORZdLMmuYp91E.safetensors", phononModelLang = "fi", estimatedMb = 75),
        NeuralVoicePreset("phonon:fi_juha", "Juha (Phonon FI-FI)", NeuralTtsFamily.PHONON, "fi-fi", "Finlandês", "Masculina", "Voz neural Phonon (FI-FI) • masculina", phononVoiceName = "Juha", phononVoiceFile = "voices/CcbGTEi5TjGqfxy8.safetensors", phononModelLang = "fi", estimatedMb = 75),
        NeuralVoicePreset("phonon:no_hanne", "Hanne (Phonon NO-NO)", NeuralTtsFamily.PHONON, "no-no", "Norueguês", "Feminina", "Voz neural Phonon (NO-NO) • feminina", phononVoiceName = "Hanne", phononVoiceFile = "voices/TpKpxbBelOMORwqI.safetensors", phononModelLang = "no", estimatedMb = 75),
        NeuralVoicePreset("phonon:no_marte", "Marte (Phonon NO-NO)", NeuralTtsFamily.PHONON, "no-no", "Norueguês", "Feminina", "Voz neural Phonon (NO-NO) • feminina", phononVoiceName = "Marte", phononVoiceFile = "voices/SiKWGHafDxoBjXeT.safetensors", phononModelLang = "no", estimatedMb = 75),
        NeuralVoicePreset("phonon:no_eirik", "Eirik (Phonon NO-NO)", NeuralTtsFamily.PHONON, "no-no", "Norueguês", "Masculina", "Voz neural Phonon (NO-NO) • masculina", phononVoiceName = "Eirik", phononVoiceFile = "voices/6xtZodQeUOVgDiC9.safetensors", phononModelLang = "no", estimatedMb = 75),
        NeuralVoicePreset("phonon:no_morten", "Morten (Phonon NO-NO)", NeuralTtsFamily.PHONON, "no-no", "Norueguês", "Masculina", "Voz neural Phonon (NO-NO) • masculina", phononVoiceName = "Morten", phononVoiceFile = "voices/Zmp54cW7BVIYDY3P.safetensors", phononModelLang = "no", estimatedMb = 75),
        NeuralVoicePreset("phonon:no_kjetil", "Kjetil (Phonon NO-NO)", NeuralTtsFamily.PHONON, "no-no", "Norueguês", "Masculina", "Voz neural Phonon (NO-NO) • masculina", phononVoiceName = "Kjetil", phononVoiceFile = "voices/43ZbaUGrnA3H4fWf.safetensors", phononModelLang = "no", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_yui", "Yui (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Feminina", "Voz neural Phonon (JA-JP) • feminina", phononVoiceName = "Yui", phononVoiceFile = "voices/hbEXKABK1hUi4NQZ.safetensors", phononModelLang = "ja", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_rina", "Rina (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Feminina", "Voz neural Phonon (JA-JP) • feminina", phononVoiceName = "Rina", phononVoiceFile = "voices/NzvUwgIwDOX0yHRH.safetensors", phononModelLang = "ja", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_haruka", "Haruka (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Feminina", "Voz neural Phonon (JA-JP) • feminina", phononVoiceName = "Haruka", phononVoiceFile = "voices/DKEh7gWf5QisCWB8.safetensors", phononModelLang = "ja", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_kenji", "Kenji (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Masculina", "Voz neural Phonon (JA-JP) • masculina", phononVoiceName = "Kenji", phononVoiceFile = "voices/P9Jm4SxNHyfNo00n.safetensors", phononModelLang = "ja", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_takumi", "Takumi (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Masculina", "Voz neural Phonon (JA-JP) • masculina", phononVoiceName = "Takumi", phononVoiceFile = "voices/X4bPnlXBXoWuBrEY.safetensors", phononModelLang = "ja", estimatedMb = 75),
        NeuralVoicePreset("phonon:ja_haruto", "Haruto (Phonon JA-JP)", NeuralTtsFamily.PHONON, "ja-jp", "Japonês", "Masculina", "Voz neural Phonon (JA-JP) • masculina", phononVoiceName = "Haruto", phononVoiceFile = "voices/oTELpIPLXz0V1T0X.safetensors", phononModelLang = "ja", estimatedMb = 75),
    )

    // ==================== KITTEN TTS 2 NANO (KittenML, catálogo kitten-tts-2-nano) ====================
    private val KITTEN_VOICES: List<NeuralVoicePreset> = listOf(
        NeuralVoicePreset("kitten:pt_juliana", "Juliana (Kitten PT-BR)", NeuralTtsFamily.KITTEN, "pt-BR", "Português (Brasil)", "Feminina", "Voz neural leve Kitten TTS 2 Nano • feminina 1", kittenVoiceKey = "juliana", kittenModelLang = "pt", estimatedMb = 21),
        NeuralVoicePreset("kitten:pt_larissa", "Larissa (Kitten PT-BR)", NeuralTtsFamily.KITTEN, "pt-BR", "Português (Brasil)", "Feminina", "Voz neural leve Kitten TTS 2 Nano • feminina 2", kittenVoiceKey = "larissa", kittenModelLang = "pt", estimatedMb = 21),
        NeuralVoicePreset("kitten:pt_gustavo", "Gustavo (Kitten PT-BR)", NeuralTtsFamily.KITTEN, "pt-BR", "Português (Brasil)", "Masculina", "Voz neural leve Kitten TTS 2 Nano • masculina 1", kittenVoiceKey = "gustavo", kittenModelLang = "pt", estimatedMb = 21),
        NeuralVoicePreset("kitten:pt_caio", "Caio (Kitten PT-BR)", NeuralTtsFamily.KITTEN, "pt-BR", "Português (Brasil)", "Masculina", "Voz neural leve Kitten TTS 2 Nano • masculina 2", kittenVoiceKey = "caio", kittenModelLang = "pt", estimatedMb = 21)
    )

    // ==================== PARADEE-8M (Sintetizador ONNX independente, ~8,5 MB INT8) ====================
    private val PARADEE_VOICES: List<NeuralVoicePreset> = listOf(
        // Português Brasil — eraldohug/Paradee-8M-PtBr (1 arquivo ONNX por voz, Apache 2.0)
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}pf_dora",
            displayName = "Dora (Paradee PT-BR)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "pt-BR",
            languageLabelPt = "Português (Brasil)",
            gender = "Feminina",
            styleNotePt = "Motor Paradee-8M PT-BR dedicado (~8,5 MB) • feminino natural e ultra-rápido em CPU",
            estimatedMb = 9,
            paradeeVoiceKey = "pf_dora",
            paradeePackKey = PARADEE_PACK_PT_BR,
            paradeeModelFile = "paradee_dora_int8.onnx",
            paradeeRemotePath = "onnx/paradee_dora_int8.onnx",
            paradeeVoiceIndex = 0
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}pm_alex",
            displayName = "Alex (Paradee PT-BR)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "pt-BR",
            languageLabelPt = "Português (Brasil)",
            gender = "Masculina",
            styleNotePt = "Motor Paradee-8M PT-BR dedicado (~8,5 MB) • masculino claro e ultra-rápido em CPU",
            estimatedMb = 9,
            paradeeVoiceKey = "pm_alex",
            paradeePackKey = PARADEE_PACK_PT_BR,
            paradeeModelFile = "paradee_alex_int8.onnx",
            paradeeRemotePath = "onnx/paradee_alex_int8.onnx",
            paradeeVoiceIndex = 0
        ),
        // Multilíngue oficial — sahilmahendrakar/Paradee-8M-v1.3 (8 vozes no mesmo arquivo ~8,5 MB, Apache 2.0)
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}af_heart",
            displayName = "Heart (Paradee EN-US)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "en-US",
            languageLabelPt = "Inglês (EUA)",
            gender = "Feminina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz principal americana em CPU",
            estimatedMb = 9,
            paradeeVoiceKey = "af_heart",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 0
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}am_puck",
            displayName = "Puck (Paradee EN-US)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "en-US",
            languageLabelPt = "Inglês (EUA)",
            gender = "Masculina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz masculina americana dinâmica",
            estimatedMb = 9,
            paradeeVoiceKey = "am_puck",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 2
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}bf_isabella",
            displayName = "Isabella (Paradee EN-GB)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "en-GB",
            languageLabelPt = "Inglês (Reino Unido)",
            gender = "Feminina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz feminina britânica literária",
            estimatedMb = 9,
            paradeeVoiceKey = "bf_isabella",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 1
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}bm_fable",
            displayName = "Fable (Paradee EN-GB)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "en-GB",
            languageLabelPt = "Inglês (Reino Unido)",
            gender = "Masculina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz masculina britânica narrativa",
            estimatedMb = 9,
            paradeeVoiceKey = "bm_fable",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 3
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}em_alex",
            displayName = "Alex (Paradee ES)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "es-ES",
            languageLabelPt = "Espanhol",
            gender = "Masculina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz masculina espanhola",
            estimatedMb = 9,
            paradeeVoiceKey = "em_alex",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 7
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}ff_siwis",
            displayName = "Siwis (Paradee FR)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "fr-FR",
            languageLabelPt = "Francês",
            gender = "Feminina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz feminina francesa natural",
            estimatedMb = 9,
            paradeeVoiceKey = "ff_siwis",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 6
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}hf_alpha",
            displayName = "Alpha (Paradee HI)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "hi-IN",
            languageLabelPt = "Hindi",
            gender = "Feminina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz feminina hindi",
            estimatedMb = 9,
            paradeeVoiceKey = "hf_alpha",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 4
        ),
        NeuralVoicePreset(
            id = "${PARADEE_PREFIX}hm_omega",
            displayName = "Omega (Paradee HI)",
            family = NeuralTtsFamily.PARADEE,
            languageCode = "hi-IN",
            languageLabelPt = "Hindi",
            gender = "Masculina",
            styleNotePt = "Paradee-8M v1.3 oficial • voz masculina hindi",
            estimatedMb = 9,
            paradeeVoiceKey = "hm_omega",
            paradeePackKey = PARADEE_PACK_MULTI,
            paradeeModelFile = "paradee_int8.onnx",
            paradeeRemotePath = "onnx/paradee_int8.onnx",
            paradeeVoiceIndex = 5
        )
    )

    fun paradeeVoicesForPack(packKey: String): List<NeuralVoicePreset> =
        PARADEE_VOICES.filter { it.paradeePackKey == packKey }

    val ALL_VOICES: List<NeuralVoicePreset> = buildList {
        addAll(KOKORO_ORIGINAL_VOICES.filter { it.family == NeuralTtsFamily.KOKORO })
        addAll(PARADEE_VOICES)
        addAll(KOKORO_ORIGINAL_VOICES.filter { it.family != NeuralTtsFamily.KOKORO })
        addAll(PHONON_VOICES)
        addAll(KITTEN_VOICES)
    }

    fun findVoice(id: String?): NeuralVoicePreset? {
        if (id.isNullOrBlank()) return null
        return ALL_VOICES.firstOrNull { it.id == id }
    }

    /**
     * Resolves a canonical voice ID or a legacy saved ID (such as `kokoro_paradee:*` from older builds)
     * without breaking existing user preferences or book voice profiles.
     */
    fun resolveVoiceOrLegacy(id: String?): NeuralVoicePreset? {
        if (id.isNullOrBlank()) return null
        findVoice(id)?.let { return it }
        if (id.startsWith(LEGACY_KOKORO_PARADEE_PREFIX)) {
            val suffix = id.removePrefix(LEGACY_KOKORO_PARADEE_PREFIX)
            findVoice("$PARADEE_PREFIX$suffix")?.let { return it }
            findVoice("kokoro:$suffix")?.let { return it }
        }
        return when (id) {
            "kokoro:em_santa" -> findVoice("kokoro:em_alex")
            "pocket:alba_pt", "pocket:azelma_en" -> findVoice("pocket:alba_casual")
            "pocket:marius_pt", "pocket:jean_en" -> findVoice("pocket:rafael")
            else -> null
        }
    }

    fun findPhononVoiceByFileName(normalizedBaseName: String): NeuralVoicePreset? {
        val clean = normalizedBaseName.substringAfterLast('/').lowercase()
        if (!clean.endsWith(".safetensors")) return null
        val stem = clean.removeSuffix(".safetensors")
        return PHONON_VOICES.firstOrNull { preset ->
            val fileBase = preset.phononVoiceFile.orEmpty().substringAfterLast('/').lowercase()
            fileBase == clean || preset.phononVoiceName.orEmpty().lowercase() == stem
        }
    }

    fun availableLanguageFilters(): List<Pair<String, String>> {
        val seen = linkedMapOf("ALL" to "Todos os Idiomas")
        ALL_VOICES.forEach { v ->
            val prefix = v.languageCode.substringBefore('-').lowercase()
            val label = when (prefix) {
                "pt" -> "Português"
                "en" -> "Inglês"
                "es" -> "Espanhol"
                "fr" -> "Francês"
                "de" -> "Alemão"
                "it" -> "Italiano"
                "ja" -> "Japonês"
                "zh" -> "Chinês"
                "hi" -> "Hindi"
                "ru" -> "Russo"
                "ar" -> "Árabe"
                "nl" -> "Holandês"
                "pl" -> "Polonês"
                "tr" -> "Turco"
                "vi" -> "Vietnamita"
                "uk" -> "Ucraniano"
                "sv" -> "Sueco"
                "no" -> "Norueguês"
                "da" -> "Dinamarquês"
                "fi" -> "Finlandês"
                "cs" -> "Tcheco"
                "ro" -> "Romeno"
                "el" -> "Grego"
                "ca" -> "Catalão"
                "ko" -> "Coreano"
                "hu" -> "Húngaro"
                "fa" -> "Persa"
                "sw" -> "Suaíli"
                "cy" -> "Galês"
                else -> v.languageLabelPt
            }
            seen.putIfAbsent(prefix, label)
        }
        return seen.entries.map { it.key to it.value }
    }

    fun decodeClonedVoicesJson(raw: String?): List<ClonedVoiceProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val parser = SimpleJsonReader(raw)
            val root = parser.parseValue() as? List<*> ?: return@runCatching emptyList()
            buildList {
                for (entry in root) {
                    val map = entry as? Map<*, *> ?: continue
                    val id = map["id"] as? String ?: ""
                    val name = map["name"] as? String ?: ""
                    if (id.isBlank() || name.isBlank()) continue
                    val embRaw = map["emb"] as? List<*>
                    val emb = embRaw?.mapNotNull { (it as? Number)?.toFloat() } ?: emptyList()
                    add(
                        ClonedVoiceProfile(
                            id = id,
                            name = name,
                            languageCode = (map["lang"] as? String)?.ifBlank { null } ?: "pt-BR",
                            baseVoiceId = (map["baseVoiceId"] as? String)?.ifBlank { null } ?: "kokoro:pf_dora",
                            sampleAudioPath = (map["samplePath"] as? String).orEmpty(),
                            durationMs = (map["durationMs"] as? Number)?.toLong() ?: 0L,
                            medianF0Hz = (map["f0"] as? Number)?.toFloat() ?: 165f,
                            pitchRatio = ((map["pitchRatio"] as? Number)?.toFloat() ?: 1f).coerceIn(0.68f, 1.48f),
                            brightnessTilt = ((map["brightness"] as? Number)?.toFloat() ?: 0.5f).coerceIn(0f, 1f),
                            cadenceRate = ((map["cadence"] as? Number)?.toFloat() ?: 1f).coerceIn(0.75f, 1.25f),
                            referenceText = (map["refText"] as? String).orEmpty(),
                            styleEmbedding256 = emb,
                            createdAtMillis = (map["ts"] as? Number)?.toLong() ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeClonedVoicesJson(list: List<ClonedVoiceProfile>): String {
        val sb = StringBuilder(list.size * 256 + 4)
        sb.append('[')
        list.forEachIndexed { idx, c ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":").append(jsonQuote(c.id))
            sb.append(",\"name\":").append(jsonQuote(c.name))
            sb.append(",\"lang\":").append(jsonQuote(c.languageCode))
            sb.append(",\"baseVoiceId\":").append(jsonQuote(c.baseVoiceId))
            sb.append(",\"samplePath\":").append(jsonQuote(c.sampleAudioPath))
            sb.append(",\"durationMs\":").append(c.durationMs)
            sb.append(",\"f0\":").append(if (c.medianF0Hz.isFinite()) c.medianF0Hz else 165f)
            sb.append(",\"pitchRatio\":").append(if (c.pitchRatio.isFinite()) c.pitchRatio else 1f)
            sb.append(",\"brightness\":").append(if (c.brightnessTilt.isFinite()) c.brightnessTilt else 0.5f)
            sb.append(",\"cadence\":").append(if (c.cadenceRate.isFinite()) c.cadenceRate else 1f)
            if (c.referenceText.isNotBlank()) {
                sb.append(",\"refText\":").append(jsonQuote(c.referenceText))
            }
            sb.append(",\"ts\":").append(c.createdAtMillis)
            if (c.styleEmbedding256.isNotEmpty()) {
                sb.append(",\"emb\":[")
                c.styleEmbedding256.forEachIndexed { eIdx, v ->
                    if (eIdx > 0) sb.append(',')
                    sb.append(if (v.isFinite()) v else 0f)
                }
                sb.append(']')
            }
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    private fun jsonQuote(value: String): String {
        val sb = StringBuilder(value.length + 4)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class SimpleJsonReader(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) return null
            return when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { pos += 4; true }
                'f' -> { pos += 5; false }
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < s.length && s[pos] == ':') pos++
                val valObj = parseValue()
                map[key] = valObj
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == '}') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == ']') {
                    pos++
                    break
                } else {
                    break
                }
            }
            return list
        }

        private fun parseString(): String {
            if (pos >= s.length || s[pos] != '"') return ""
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '"') break
                if (c == '\\' && pos < s.length) {
                    when (val esc = s[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= s.length) {
                            val code = s.substring(pos, pos + 4).toIntOrNull(16) ?: 0
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < s.length && s[pos] !in charArrayOf(',', '}', ']', ' ', '\n', '\r', '\t')) {
                pos++
            }
            val token = s.substring(start, pos)
            return if (token.contains('.') || token.contains('e') || token.contains('E')) {
                token.toDoubleOrNull() ?: 0.0
            } else {
                token.toLongOrNull() ?: 0L
            }
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

