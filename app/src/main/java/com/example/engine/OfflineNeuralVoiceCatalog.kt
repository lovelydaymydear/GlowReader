package com.example.engine


enum class NeuralTtsFamily(
    val id: String,
    val labelPt: String,
    val shortLabel: String,
    val descriptionPt: String
) {
    KOKORO(
        id = "KOKORO",
        labelPt = "Kokoro TTS (82M)",
        shortLabel = "Kokoro",
        descriptionPt = "Rede neural compacta (~86 MB base) com 9 idiomas e vozes expressivas offline"
    ),
    PARLER(
        id = "PARLER",
        labelPt = "Parler / ParadeeVozes",
        shortLabel = "Parler",
        descriptionPt = "Vozes narrativas globais com prosódia expressiva (25+ idiomas offline)"
    ),
    POCKET(
        id = "POCKET",
        labelPt = "Pocket TTS (Kyutai)",
        shortLabel = "Pocket",
        descriptionPt = "Clonagem instantânea zero-shot e síntese neural ultrarrápida em CPU"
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
    val piperSubPath: String? = null,
    val estimatedMb: Int = 2,
    val supportsZeroShotClone: Boolean = false,
    val prosodyWarmth: Float = 0f,
    val prosodyPitchMul: Float = 1.0f
) {
    val isKokoroBacked: Boolean get() = !kokoroSpeakerKey.isNullOrBlank()
    val isPiperBacked: Boolean get() = !piperSubPath.isNullOrBlank()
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
    const val KOKORO_MODEL_URL =
        "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/onnx/model_quantized.onnx"
    const val KOKORO_TOKENIZER_URL =
        "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/tokenizer.json"

    fun kokoroVoiceBinUrl(speakerKey: String): String =
        "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/voices/$speakerKey.bin"

    fun piperOnnxUrl(subPath: String): String =
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/$subPath"

    fun piperConfigUrl(subPath: String): String =
        "https://huggingface.co/rhasspy/piper-voices/resolve/main/$subPath.json"

    val CREATOR_CREDITS: List<NeuralModelCreatorCredit> = listOf(
        NeuralModelCreatorCredit(
            id = "kokoro",
            projectName = "Kokoro-82M & Kokoro ONNX",
            authors = "hexgrad • Yinghao Aaron Li (StyleTTS 2) • onnx-community",
            license = "Apache 2.0",
            sourceRepo = "huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX",
            rolePt = "Modelo neural compacto de 82M parâmetros para síntese de voz natural multilíngue."
        ),
        NeuralModelCreatorCredit(
            id = "pocket_tts",
            projectName = "Pocket TTS (Kyutai Labs)",
            authors = "Kyutai Labs — Alexandre Défossez, Neil Zeghidour, Manu Orsini et al.",
            license = "CC-BY-4.0 / Apache 2.0",
            sourceRepo = "github.com/kyutai-labs/pocket-tts",
            rolePt = "Inspiração e arquitetura leve de clonagem vocal zero-shot e fluxo contínuo em CPU."
        ),
        NeuralModelCreatorCredit(
            id = "parler_tts",
            projectName = "Parler-TTS (ParadeeVozes)",
            authors = "Hugging Face — Yoach Lacombe, Sanchit Gandhi & Colaboradores",
            license = "Apache 2.0",
            sourceRepo = "github.com/huggingface/parler-tts",
            rolePt = "Perfis expressivos controláveis de narração, tom cálido e ritmo literário."
        ),
        NeuralModelCreatorCredit(
            id = "piper_vits",
            projectName = "Piper VITS Open Voices",
            authors = "Michael Hansen (Rhasspy) & Comunidade Open Voices",
            license = "MIT",
            sourceRepo = "huggingface.co/rhasspy/piper-voices",
            rolePt = "Pacotes neurais VITS offline cobrindo mais de 25 idiomas globais em alta velocidade."
        ),
        NeuralModelCreatorCredit(
            id = "onnx_runtime",
            projectName = "ONNX Runtime Mobile",
            authors = "Microsoft Corporation & Colaboradores ONNX",
            license = "MIT",
            sourceRepo = "onnxruntime.ai",
            rolePt = "Motor de inferência neural local rodando 100% offline no processador do dispositivo."
        )
    )

    val ALL_VOICES: List<NeuralVoicePreset> = listOf(
        // ==================== KOKORO-82M (Todos os 9 idiomas oficiais) ====================
        // Português (p)
        NeuralVoicePreset("kokoro:pf_dora", "Dora (Kokoro)", NeuralTtsFamily.KOKORO, "pt-BR", "Português", "Feminina", "Natural e clara para livros", kokoroSpeakerKey = "pf_dora", estimatedMb = 1),
        NeuralVoicePreset("kokoro:pm_alex", "Alex (Kokoro)", NeuralTtsFamily.KOKORO, "pt-BR", "Português", "Masculina", "Timbre firme e equilibrado", kokoroSpeakerKey = "pm_alex", estimatedMb = 1),
        NeuralVoicePreset("kokoro:pm_santa", "Santa (Kokoro)", NeuralTtsFamily.KOKORO, "pt-PT", "Português (EU/BR)", "Masculina", "Grave e envolvente", kokoroSpeakerKey = "pm_santa", estimatedMb = 1),

        // Inglês EUA (a)
        NeuralVoicePreset("kokoro:af_heart", "Heart (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Principal de altíssima naturalidade", kokoroSpeakerKey = "af_heart", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_bella", "Bella (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Suave para ficção e romance", kokoroSpeakerKey = "af_bella", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_nicole", "Nicole (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Sussurro intimista ASMR", kokoroSpeakerKey = "af_nicole", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_sarah", "Sarah (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Clara para não-ficção", kokoroSpeakerKey = "af_sarah", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_sky", "Sky (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Jovem e vibrante", kokoroSpeakerKey = "af_sky", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_nova", "Nova (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Expressiva e moderna", kokoroSpeakerKey = "af_nova", estimatedMb = 1),
        NeuralVoicePreset("kokoro:af_aoede", "Aoede (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Feminina", "Musa literária", kokoroSpeakerKey = "af_aoede", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_adam", "Adam (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Narrador clássico profundo", kokoroSpeakerKey = "am_adam", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_michael", "Michael (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Quente e conversacional", kokoroSpeakerKey = "am_michael", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_fenrir", "Fenrir (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Dramática para fantasia", kokoroSpeakerKey = "am_fenrir", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_onyx", "Onyx (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Ressonância grave", kokoroSpeakerKey = "am_onyx", estimatedMb = 1),
        NeuralVoicePreset("kokoro:am_puck", "Puck (Kokoro)", NeuralTtsFamily.KOKORO, "en-US", "Inglês (EUA)", "Masculina", "Dinâmica para diálogos", kokoroSpeakerKey = "am_puck", estimatedMb = 1),

        // Inglês UK (b)
        NeuralVoicePreset("kokoro:bf_emma", "Emma (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Britânica refinada", kokoroSpeakerKey = "bf_emma", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bf_isabella", "Isabella (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Doce e literária", kokoroSpeakerKey = "bf_isabella", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bf_alice", "Alice (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Feminina", "Articulada e calma", kokoroSpeakerKey = "bf_alice", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_george", "George (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Cavalheiro britânico", kokoroSpeakerKey = "bm_george", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_lewis", "Lewis (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Séria e firme", kokoroSpeakerKey = "bm_lewis", estimatedMb = 1),
        NeuralVoicePreset("kokoro:bm_daniel", "Daniel (Kokoro UK)", NeuralTtsFamily.KOKORO, "en-GB", "Inglês (Reino Unido)", "Masculina", "Contemporânea UK", kokoroSpeakerKey = "bm_daniel", estimatedMb = 1),

        // Espanhol (e)
        NeuralVoicePreset("kokoro:ef_dora", "Dora (Kokoro ES)", NeuralTtsFamily.KOKORO, "es-ES", "Espanhol", "Feminina", "Fluente e cálida", kokoroSpeakerKey = "ef_dora", estimatedMb = 1),
        NeuralVoicePreset("kokoro:em_alex", "Alex (Kokoro ES)", NeuralTtsFamily.KOKORO, "es-ES", "Espanhol", "Masculina", "Clara para leitura longa", kokoroSpeakerKey = "em_alex", estimatedMb = 1),
        NeuralVoicePreset("kokoro:em_santa", "Santa (Kokoro ES)", NeuralTtsFamily.KOKORO, "es-MX", "Espanhol", "Masculina", "Grave e serena", kokoroSpeakerKey = "em_santa", estimatedMb = 1),

        // Francês (f)
        NeuralVoicePreset("kokoro:ff_siwis", "Siwis (Kokoro FR)", NeuralTtsFamily.KOKORO, "fr-FR", "Francês", "Feminina", "Francesa natural e suave", kokoroSpeakerKey = "ff_siwis", estimatedMb = 1),

        // Italiano (i)
        NeuralVoicePreset("kokoro:if_sara", "Sara (Kokoro IT)", NeuralTtsFamily.KOKORO, "it-IT", "Italiano", "Feminina", "Melódica italiana", kokoroSpeakerKey = "if_sara", estimatedMb = 1),
        NeuralVoicePreset("kokoro:im_nicola", "Nicola (Kokoro IT)", NeuralTtsFamily.KOKORO, "it-IT", "Italiano", "Masculina", "Expressiva italiana", kokoroSpeakerKey = "im_nicola", estimatedMb = 1),

        // Japonês (j)
        NeuralVoicePreset("kokoro:jf_alpha", "Alpha (Kokoro JP)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Feminina", "Clara para light novels", kokoroSpeakerKey = "jf_alpha", estimatedMb = 1),
        NeuralVoicePreset("kokoro:jf_gongitsune", "Gongitsune (Kokoro JP)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Feminina", "Contação de histórias", kokoroSpeakerKey = "jf_gongitsune", estimatedMb = 1),
        NeuralVoicePreset("kokoro:jm_kumo", "Kumo (Kokoro JP)", NeuralTtsFamily.KOKORO, "ja-JP", "Japonês", "Masculina", "Serena japonesa", kokoroSpeakerKey = "jm_kumo", estimatedMb = 1),

        // Chinês Mandarim (z)
        NeuralVoicePreset("kokoro:zf_xiaobei", "Xiaobei (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Feminina", "Mandarim vívida", kokoroSpeakerKey = "zf_xiaobei", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zf_xiaoxiao", "Xiaoxiao (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Feminina", "Suave e moderna", kokoroSpeakerKey = "zf_xiaoxiao", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zm_yunjian", "Yunjian (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Masculina", "Narrativa épica", kokoroSpeakerKey = "zm_yunjian", estimatedMb = 1),
        NeuralVoicePreset("kokoro:zm_yunxi", "Yunxi (Kokoro ZH)", NeuralTtsFamily.KOKORO, "zh-CN", "Chinês (Mandarim)", "Masculina", "Jovem e nítida", kokoroSpeakerKey = "zm_yunxi", estimatedMb = 1),

        // Hindi (h)
        NeuralVoicePreset("kokoro:hf_alpha", "Alpha (Kokoro HI)", NeuralTtsFamily.KOKORO, "hi-IN", "Hindi", "Feminina", "Hindi clara", kokoroSpeakerKey = "hf_alpha", estimatedMb = 1),
        NeuralVoicePreset("kokoro:hm_omega", "Omega (Kokoro HI)", NeuralTtsFamily.KOKORO, "hi-IN", "Hindi", "Masculina", "Hindi firme", kokoroSpeakerKey = "hm_omega", estimatedMb = 1),

        // ==================== PARLER / PARADEEVOZES + PIPER VITS (Todos os idiomas globais) ====================
        NeuralVoicePreset("parler:pt_br_faber", "Faber (ParadeeVozes PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Narrativa VITS PT-BR fluida e natural", piperSubPath = "pt/pt_BR/faber/medium/pt_BR-faber-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:pt_br_cadu", "Cadu (ParadeeVozes PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Timbre brasileiro encorpado", piperSubPath = "pt/pt_BR/cadu/medium/pt_BR-cadu-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:pt_br_edresson", "Edresson (ParadeeVozes PT-BR)", NeuralTtsFamily.PARLER, "pt-BR", "Português (Brasil)", "Masculina", "Leve e veloz", piperSubPath = "pt/pt_BR/edresson/low/pt_BR-edresson-low.onnx", estimatedMb = 28),
        NeuralVoicePreset("parler:pt_pt_tugao", "Tugão (ParadeeVozes PT-PT)", NeuralTtsFamily.PARLER, "pt-PT", "Português (Portugal)", "Masculina", "Sotaque europeu autêntico", piperSubPath = "pt/pt_PT/tug%C3%A3o/medium/pt_PT-tug%C3%A3o-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:pt_br_storyteller", "Parler Literária PT", NeuralTtsFamily.PARLER, "pt-BR", "Português", "Feminina", "Estilo Parler cálido para romances", kokoroSpeakerKey = "pf_dora", estimatedMb = 1, prosodyWarmth = 0.25f, prosodyPitchMul = 0.98f),
        NeuralVoicePreset("parler:en_us_lessac", "Lessac (Parler EN-US)", NeuralTtsFamily.PARLER, "en-US", "Inglês (EUA)", "Feminina", "Alta expressividade de audiolivro", piperSubPath = "en/en_US/lessac/medium/en_US-lessac-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:en_us_ryan", "Ryan (Parler EN-US)", NeuralTtsFamily.PARLER, "en-US", "Inglês (EUA)", "Masculina", "Grave e nítida", piperSubPath = "en/en_US/ryan/medium/en_US-ryan-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:en_gb_alba", "Alba (Parler EN-GB)", NeuralTtsFamily.PARLER, "en-GB", "Inglês (Reino Unido)", "Feminina", "Escocesa/britânica expressiva", piperSubPath = "en/en_GB/alba/medium/en_GB-alba-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:es_es_davefx", "DaveFX (Parler ES-ES)", NeuralTtsFamily.PARLER, "es-ES", "Espanhol (Espanha)", "Masculina", "Castelhano natural", piperSubPath = "es/es_ES/davefx/medium/es_ES-davefx-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:es_mx_ald", "Ald (Parler ES-MX)", NeuralTtsFamily.PARLER, "es-MX", "Espanhol (México)", "Masculina", "Latino-americana fluida", piperSubPath = "es/es_MX/ald/medium/es_MX-ald-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:es_ar_daniela", "Daniela (Parler ES-AR)", NeuralTtsFamily.PARLER, "es-AR", "Espanhol (Argentina)", "Feminina", "Portenha expressiva", piperSubPath = "es/es_AR/daniela/high/es_AR-daniela-high.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:fr_fr_siwis", "Siwis (Parler FR)", NeuralTtsFamily.PARLER, "fr-FR", "Francês", "Feminina", "Francesa literária", piperSubPath = "fr/fr_FR/siwis/medium/fr_FR-siwis-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:de_de_thorsten", "Thorsten (Parler DE)", NeuralTtsFamily.PARLER, "de-DE", "Alemão", "Masculina", "Alemã padrão nítida", piperSubPath = "de/de_DE/thorsten/medium/de_DE-thorsten-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:de_de_kerstin", "Kerstin (Parler DE)", NeuralTtsFamily.PARLER, "de-DE", "Alemão", "Feminina", "Alemã suave", piperSubPath = "de/de_DE/kerstin/low/de_DE-kerstin-low.onnx", estimatedMb = 28),
        NeuralVoicePreset("parler:it_it_paola", "Paola (Parler IT)", NeuralTtsFamily.PARLER, "it-IT", "Italiano", "Feminina", "Italiana clara", piperSubPath = "it/it_IT/paola/medium/it_IT-paola-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:nl_nl_mls", "Nathalie (Parler NL)", NeuralTtsFamily.PARLER, "nl-NL", "Holandês", "Feminina", "Neerlandesa equilibrada", piperSubPath = "nl/nl_NL/nathalie/medium/nl_NL-nathalie-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:pl_pl_gosia", "Gosia (Parler PL)", NeuralTtsFamily.PARLER, "pl-PL", "Polonês", "Feminina", "Polonesa nítida", piperSubPath = "pl/pl_PL/gosia/medium/pl_PL-gosia-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:ru_ru_irina", "Irina (Parler RU)", NeuralTtsFamily.PARLER, "ru-RU", "Russo", "Feminina", "Russa natural", piperSubPath = "ru/ru_RU/irina/medium/ru_RU-irina-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:uk_ua_lada", "Lada (Parler UK)", NeuralTtsFamily.PARLER, "uk-UA", "Ucraniano", "Feminina", "Ucraniana fluida", piperSubPath = "uk/uk_UA/lada/x_low/uk_UA-lada-x_low.onnx", estimatedMb = 28),
        NeuralVoicePreset("parler:tr_tr_dfki", "DFKI (Parler TR)", NeuralTtsFamily.PARLER, "tr-TR", "Turco", "Masculina", "Turca clara", piperSubPath = "tr/tr_TR/dfki/medium/tr_TR-dfki-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:vi_vn_vais1000", "Vais1000 (Parler VI)", NeuralTtsFamily.PARLER, "vi-VN", "Vietnamita", "Feminina", "Vietnamita tonal", piperSubPath = "vi/vi_VN/vais1000/medium/vi_VN-vais1000-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:ar_jo_kareem", "Kareem (Parler AR)", NeuralTtsFamily.PARLER, "ar-JO", "Árabe", "Masculina", "Árabe clássico claro", piperSubPath = "ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:zh_cn_huayan", "Huayan (Parler ZH)", NeuralTtsFamily.PARLER, "zh-CN", "Chinês (Mandarim)", "Feminina", "Mandarim claro", piperSubPath = "zh/zh_CN/huayan/medium/zh_CN-huayan-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:sv_se_nst", "NST (Parler SV)", NeuralTtsFamily.PARLER, "sv-SE", "Sueco", "Masculina", "Sueca natural", piperSubPath = "sv/sv_SE/nst/medium/sv_SE-nst-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:no_no_talesyntese", "Talesyntese (Parler NO)", NeuralTtsFamily.PARLER, "no-NO", "Norueguês", "Masculina", "Norueguesa nítida", piperSubPath = "no/no_NO/talesyntese/medium/no_NO-talesyntese-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:da_dk_talesyntese", "Talesyntese (Parler DA)", NeuralTtsFamily.PARLER, "da-DK", "Dinamarquês", "Masculina", "Dinamarquesa nítida", piperSubPath = "da/da_DK/talesyntese/medium/da_DK-talesyntese-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:fi_fi_harri", "Harri (Parler FI)", NeuralTtsFamily.PARLER, "fi-FI", "Finlandês", "Masculina", "Finlandesa clara", piperSubPath = "fi/fi_FI/harri/medium/fi_FI-harri-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:cs_cz_jirka", "Jirka (Parler CS)", NeuralTtsFamily.PARLER, "cs-CZ", "Tcheco", "Masculina", "Tcheca natural", piperSubPath = "cs/cs_CZ/jirka/medium/cs_CZ-jirka-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:ro_ro_mihai", "Mihai (Parler RO)", NeuralTtsFamily.PARLER, "ro-RO", "Romeno", "Masculina", "Romena clara", piperSubPath = "ro/ro_RO/mihai/medium/ro_RO-mihai-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:el_gr_rapunzelina", "Rapunzelina (Parler EL)", NeuralTtsFamily.PARLER, "el-GR", "Grego", "Feminina", "Grega natural", piperSubPath = "el/el_GR/rapunzelina/low/el_GR-rapunzelina-low.onnx", estimatedMb = 28),
        NeuralVoicePreset("parler:ca_es_upc_ona", "Ona (Parler CA)", NeuralTtsFamily.PARLER, "ca-ES", "Catalão", "Feminina", "Catalã expressiva", piperSubPath = "ca/ca_ES/upc_ona/medium/ca_ES-upc_ona-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:hu_hu_anna", "Anna (Parler HU)", NeuralTtsFamily.PARLER, "hu-HU", "Húngaro", "Feminina", "Húngara nítida", piperSubPath = "hu/hu_HU/anna/medium/hu_HU-anna-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:hi_in_pratham", "Pratham (Parler HI)", NeuralTtsFamily.PARLER, "hi-IN", "Hindi", "Masculina", "Hindi expressiva", piperSubPath = "hi/hi_IN/pratham/medium/hi_IN-pratham-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:fa_ir_amir", "Amir (Parler FA)", NeuralTtsFamily.PARLER, "fa-IR", "Persa", "Masculina", "Persa clara", piperSubPath = "fa/fa_IR/amir/medium/fa_IR-amir-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:sw_cd_lanfrica", "Lanfrica (Parler SW)", NeuralTtsFamily.PARLER, "sw-CD", "Suaíli", "Masculina", "Suaíli africana", piperSubPath = "sw/sw_CD/lanfrica/medium/sw_CD-lanfrica-medium.onnx", estimatedMb = 63),
        NeuralVoicePreset("parler:cy_gb_gwryw_gogleddol", "Gogleddol (Parler CY)", NeuralTtsFamily.PARLER, "cy-GB", "Galês", "Masculina", "Galesa tradicional", piperSubPath = "cy/cy_GB/gwryw_gogleddol/medium/cy_GB-gwryw_gogleddol-medium.onnx", estimatedMb = 63),

        // ==================== POCKET TTS (KYUTAI ZERO-SHOT & CPU FLOW) ====================
        NeuralVoicePreset("pocket:alba_pt", "Pocket Alba (PT/Multi)", NeuralTtsFamily.POCKET, "pt-BR", "Português", "Feminina", "Baixa latência CPU + suporte a clonagem", kokoroSpeakerKey = "pf_dora", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.15f, prosodyPitchMul = 1.02f),
        NeuralVoicePreset("pocket:marius_pt", "Pocket Marius (PT/Multi)", NeuralTtsFamily.POCKET, "pt-BR", "Português", "Masculina", "Estável e rápida + suporte a clonagem", kokoroSpeakerKey = "pm_alex", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.2f, prosodyPitchMul = 0.96f),
        NeuralVoicePreset("pocket:jean_en", "Pocket Jean (EN-US)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Masculina", "Fluidez Kyutai + zero-shot", kokoroSpeakerKey = "am_michael", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.15f, prosodyPitchMul = 0.99f),
        NeuralVoicePreset("pocket:azelma_en", "Pocket Azelma (EN-US)", NeuralTtsFamily.POCKET, "en-US", "Inglês (EUA)", "Feminina", "Clara para leitura rápida", kokoroSpeakerKey = "af_heart", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.1f, prosodyPitchMul = 1.01f),
        NeuralVoicePreset("pocket:javert_fr", "Pocket Javert (FR)", NeuralTtsFamily.POCKET, "fr-FR", "Francês", "Masculina", "Estilo Kyutai francês", kokoroSpeakerKey = "ff_siwis", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.2f, prosodyPitchMul = 0.88f),
        NeuralVoicePreset("pocket:cosette_es", "Pocket Cosette (ES)", NeuralTtsFamily.POCKET, "es-ES", "Espanhol", "Feminina", "Leve e articulada", kokoroSpeakerKey = "ef_dora", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.12f, prosodyPitchMul = 1.02f),
        NeuralVoicePreset("pocket:fantine_it", "Pocket Fantine (IT)", NeuralTtsFamily.POCKET, "it-IT", "Italiano", "Feminina", "Italiana expressiva", kokoroSpeakerKey = "if_sara", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.15f, prosodyPitchMul = 1.0f),
        NeuralVoicePreset("pocket:eponine_ja", "Pocket Eponine (JA)", NeuralTtsFamily.POCKET, "ja-JP", "Japonês", "Feminina", "Leve japonesa", kokoroSpeakerKey = "jf_alpha", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.1f, prosodyPitchMul = 1.02f),
        NeuralVoicePreset("pocket:marius_zh", "Pocket Marius (ZH)", NeuralTtsFamily.POCKET, "zh-CN", "Chinês (Mandarim)", "Masculina", "Mandarim nítido", kokoroSpeakerKey = "zm_yunxi", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.1f, prosodyPitchMul = 0.98f),
        NeuralVoicePreset("pocket:aria_hi", "Pocket Aria (HI)", NeuralTtsFamily.POCKET, "hi-IN", "Hindi", "Feminina", "Hindi fluida", kokoroSpeakerKey = "hf_alpha", estimatedMb = 1, supportsZeroShotClone = true, prosodyWarmth = 0.1f, prosodyPitchMul = 1.0f)
    )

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

