package dev.sonica.app.core.audio

/**
 * Curated 10-band AutoEQ headphone & IEM target profiles (Harman Over-Ear / In-Ear targets),
 * inspired by Plexamp's built-in AutoEQ database.
 * Band frequencies: 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz.
 */
object AutoEqProfiles {
    val ALL: List<EqPreset> = listOf(
        EqPreset("Apple AirPods Pro 2", -1.5f, listOf(0.5f, 0.2f, -0.8f, -0.5f, 0.3f, 0.8f, 1.2f, 0.6f, -1.0f, 1.0f)),
        EqPreset("Apple AirPods Max", -2.5f, listOf(1.2f, 0.8f, -0.6f, -1.2f, 0.4f, 0.2f, 2.2f, 2.5f, -0.8f, 1.5f)),
        EqPreset("Sony WH-1000XM5", -4.5f, listOf(-2.5f, -3.5f, -4.0f, -2.0f, 0.5f, 1.5f, 2.5f, 3.5f, 1.0f, 0.5f)),
        EqPreset("Sony WH-1000XM4", -5.0f, listOf(-3.0f, -4.2f, -4.5f, -2.5f, 0.8f, 1.8f, 3.0f, 3.8f, 1.5f, 1.0f)),
        EqPreset("Sony WF-1000XM5", -3.0f, listOf(-0.8f, -1.5f, -1.8f, -0.8f, 0.6f, 1.2f, 2.2f, 2.8f, 1.0f, 0.5f)),
        EqPreset("Bose QuietComfort Ultra", -3.5f, listOf(-1.5f, -2.5f, -2.2f, -0.8f, 0.8f, 1.5f, 2.0f, 2.2f, -0.5f, 1.2f)),
        EqPreset("Sennheiser HD 650", -4.0f, listOf(4.2f, 2.8f, 0.2f, -1.5f, -0.6f, -0.2f, 0.8f, 1.5f, 1.2f, 2.5f)),
        EqPreset("Sennheiser HD 600", -4.5f, listOf(4.8f, 3.2f, 0.4f, -1.0f, -0.4f, -0.5f, 0.5f, 0.8f, 1.0f, 2.0f)),
        EqPreset("Sennheiser Momentum 4", -3.5f, listOf(-1.8f, -2.6f, -2.4f, -1.0f, 0.6f, 1.2f, 1.8f, 2.4f, 0.5f, 0.8f)),
        EqPreset("Google Pixel Buds Pro 2", -2.0f, listOf(-0.5f, -1.2f, -1.0f, -0.4f, 0.5f, 1.0f, 1.6f, 1.2f, -0.8f, 0.8f)),
        EqPreset("Samsung Galaxy Buds3 Pro", -2.0f, listOf(0.4f, -0.4f, -1.0f, -0.6f, 0.5f, 0.8f, 1.2f, 0.8f, -1.2f, 0.5f)),
        EqPreset("Samsung Galaxy Buds2 Pro", -1.5f, listOf(0.6f, 0.2f, -0.6f, -0.4f, 0.3f, 0.5f, 0.8f, -0.4f, -1.5f, 0.6f)),
        EqPreset("Beyerdynamic DT 770 Pro", -4.0f, listOf(2.5f, 1.5f, -1.2f, 1.8f, 0.8f, 0.5f, 1.5f, 2.2f, -4.5f, -1.0f)),
        EqPreset("Beyerdynamic DT 990 Pro", -4.5f, listOf(4.0f, 2.2f, -1.8f, -2.0f, 0.5f, 0.8f, 1.5f, 1.8f, -5.5f, -2.0f)),
        EqPreset("Audio-Technica ATH-M50x", -3.0f, listOf(1.0f, -0.8f, -1.8f, -1.0f, 0.8f, 1.5f, 1.8f, 1.2f, -1.5f, 1.5f)),
        EqPreset("Focal Bathys", -2.5f, listOf(1.0f, 0.4f, -0.8f, -0.6f, 0.4f, 0.8f, 1.4f, 1.2f, -1.2f, 1.0f)),
        EqPreset("Moondrop Aria / Chu", -1.5f, listOf(0.8f, 0.5f, -0.4f, -0.5f, 0.2f, 0.4f, 0.6f, -0.2f, -1.0f, 1.2f)),
        EqPreset("Koss Porta Pro", -4.0f, listOf(4.5f, 2.0f, -2.2f, -3.0f, -0.5f, 1.0f, 2.8f, 3.5f, 2.0f, 2.5f))
    )

    fun search(query: String): List<EqPreset> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return ALL
        return ALL.filter { it.name.lowercase().contains(q) }
    }
}
