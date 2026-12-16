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
        descriptionPt = "Modelo neural Kokoro-82M INT8 original com prosódia padrão"
    ),
    KOKORO_PARADEE(
        id = "KOKORO_PARADEE",
        labelPt = "Kokoro Modo Paradee (Turbo)",
        shortLabel = "Kokoro Paradee",
        descriptionPt = "Vozes Kokoro-82M em modo contínuo rápido de baixa latência (compartilha os mesmos arquivos)"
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
    val prosodyPitchMul: Float = 1.0f
) {
    val isKokoroBacked: Boolean get() = (family == NeuralTtsFamily.KOKORO || family == NeuralTtsFamily.KOKORO_PARADEE) && !kokoroSpeakerKey.isNullOrBlank() && kokoroSid >= 0
    val isKokoroParadee: Boolean get() = family == NeuralTtsFamily.KOKORO_PARADEE
    val isPiperBacked: Boolean get() = !piperArchiveName.isNullOrBlank()
    val isPocketBacked: Boolean get() = family == NeuralTtsFamily.POCKET && !pocketPromptPath.isNullOrBlank()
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
    const val KOKORO_PARADEE_PREFIX = "kokoro_paradee:"

    const val SHERPA_RELEASES_BASE =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"
    const val KOKORO_ARCHIVE_URL =
        "${SHERPA_RELEASES_BASE}kokoro-int8-multi-lang-v1_0.tar.bz2"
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
            projectName = "Kokoro-82M Multi-Lang v1.0",
            authors = "hexgrad • Yinghao Aaron Li (StyleTTS 2)",
            license = "Apache 2.0",
            sourceRepo = "huggingface.co/hexgrad/Kokoro-82M",
            rolePt = "Modelo neural compacto de 82M parâmetros com 53 vozes oficiais em 9 idiomas (Original e Modo Paradee)."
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
            projectName = "Parler-TTS (ParadeeVozes)",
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

    private val KOKORO_PARADEE_VOICES: List<NeuralVoicePreset> = KOKORO_ORIGINAL_VOICES
        .filter { it.family == NeuralTtsFamily.KOKORO }
        .map { orig ->
            val cleanName = if (orig.displayName.endsWith(")")) {
                orig.displayName.dropLast(1) + " • Paradee)"
            } else {
                orig.displayName + " (Paradee)"
            }
            orig.copy(
                id = orig.id.replaceFirst("kokoro:", KOKORO_PARADEE_PREFIX),
                displayName = cleanName,
                family = NeuralTtsFamily.KOKORO_PARADEE,
                styleNotePt = "${orig.styleNotePt} • Modo Paradee contínuo rápido"
            )
        }

    val ALL_VOICES: List<NeuralVoicePreset> = buildList {
        addAll(KOKORO_ORIGINAL_VOICES.filter { it.family == NeuralTtsFamily.KOKORO })
        addAll(KOKORO_PARADEE_VOICES)
        addAll(KOKORO_ORIGINAL_VOICES.filter { it.family != NeuralTtsFamily.KOKORO })
    }

    fun findVoice(id: String?): NeuralVoicePreset? {
        if (id.isNullOrBlank()) return null
        return ALL_VOICES.firstOrNull { it.id == id }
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

