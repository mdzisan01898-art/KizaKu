// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.upscale

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renamed picture tone presets providing full SDR color-grading looks.
 */
enum class PictureTonePreset(
    val displayName: String,
    val description: String,
    val depthPercent: Int,
    val contrast: Float,
    val brightness: Int,
    val saturation: Float,
    val gamma: Float,
    val hueDegrees: Int,
    val redGain: Float = 1.0f,
    val greenGain: Float = 1.0f,
    val blueGain: Float = 1.0f,
    val shadowLift: Float = 0.0f,
    val blackCrush: Float = 0.0f
) {
    STANDARD(
        displayName = "Standard",
        description = "The source picture, unchanged",
        depthPercent = 0,
        contrast = 1.00f,
        brightness = 0,
        saturation = 1.00f,
        gamma = 1.00f,
        hueDegrees = 0
    ),
    PUNCHY(
        displayName = "Punchy",
        description = "Richer color and a little more contrast",
        depthPercent = 22,
        contrast = 1.12f,
        brightness = 2,
        saturation = 1.24f,
        gamma = 0.98f,
        hueDegrees = 0
    ),
    GOLDEN_WARM(
        displayName = "Golden Warm",
        description = "Warmer whites and natural skin tones",
        depthPercent = 8,
        contrast = 1.03f,
        brightness = 2,
        saturation = 1.06f,
        gamma = 1.00f,
        hueDegrees = 0,
        redGain = 1.08f,
        greenGain = 1.01f,
        blueGain = 0.90f
    ),
    CRISP_COOL(
        displayName = "Crisp Cool",
        description = "Cooler, crisper whites and highlights",
        depthPercent = 10,
        contrast = 1.05f,
        brightness = 0,
        saturation = 1.02f,
        gamma = 0.99f,
        hueDegrees = 0,
        redGain = 0.92f,
        greenGain = 0.99f,
        blueGain = 1.09f
    ),
    SOFT_MATTE(
        displayName = "Soft Matte",
        description = "Softer contrast, lifted shadows, gentle color",
        depthPercent = 0,
        contrast = 0.90f,
        brightness = 6,
        saturation = 0.88f,
        gamma = 1.06f,
        hueDegrees = 0,
        redGain = 1.02f,
        greenGain = 1.00f,
        blueGain = 1.03f,
        shadowLift = 0.045f
    ),
    THEATER(
        displayName = "Theater",
        description = "Filmic contrast, rich shadows, subtle warmth",
        depthPercent = 18,
        contrast = 1.14f,
        brightness = -2,
        saturation = 0.96f,
        gamma = 1.04f,
        hueDegrees = 0,
        redGain = 1.04f,
        greenGain = 1.00f,
        blueGain = 0.94f,
        blackCrush = 0.02f
    ),
    DIM_NIGHT(
        displayName = "Dim Night",
        description = "Dimmer and warmer for dark rooms",
        depthPercent = 5,
        contrast = 0.96f,
        brightness = -12,
        saturation = 0.92f,
        gamma = 1.08f,
        hueDegrees = 0,
        redGain = 1.07f,
        greenGain = 0.97f,
        blueGain = 0.84f
    ),
    PAINTERLY(
        displayName = "Painterly",
        description = "Lush foliage, warm sunlit highlights, soft skies",
        depthPercent = 16,
        contrast = 1.06f,
        brightness = 4,
        saturation = 1.18f,
        gamma = 0.97f,
        hueDegrees = 2,
        redGain = 1.03f,
        greenGain = 1.06f,
        blueGain = 0.96f,
        shadowLift = 0.02f
    ),
    HYPER_GLOW(
        displayName = "Hyper Glow",
        description = "Bold color and strong contrast",
        depthPercent = 35,
        contrast = 1.22f,
        brightness = 3,
        saturation = 1.38f,
        gamma = 0.94f,
        hueDegrees = 0,
        redGain = 1.04f,
        greenGain = 0.98f,
        blueGain = 1.08f,
        blackCrush = 0.015f
    ),
    OLED_BLACK(
        displayName = "OLED Black",
        description = "Deep ink-black shadows for high-contrast screens",
        depthPercent = 28,
        contrast = 1.18f,
        brightness = -5,
        saturation = 1.08f,
        gamma = 1.06f,
        hueDegrees = 0,
        blackCrush = 0.045f
    ),
    CUSTOM(
        displayName = "Custom",
        description = "Your own picture controls",
        depthPercent = 0,
        contrast = 1.00f,
        brightness = 0,
        saturation = 1.00f,
        gamma = 1.00f,
        hueDegrees = 0
    )
}

enum class ColorLookFilter(val displayName: String, val shaderIndex: Int) {
    OFF("Off", 0),
    MONOCHROME("Monochrome", 1),
    AMBER_SEPIA("Amber Sepia", 2),
    RETRO_FILM("Retro Film", 3)
}

enum class StylizeLookPreset(
    val displayName: String,
    val description: String,
    val shaderIndex: Int,
    val replacesRestorePass: Boolean = false
) {
    CLEAN("Clean", "The picture as it is, no look applied", 0, false),
    EDGE_CLARITY("Edge Clarity", "Sharper detail and crisper edges without halos", 1, true),
    SHADOW_NOIR("Shadow Noir", "Black and white, deep contrast, a soft vignette", 2, false),
    CYBER_GLOW("Cyber Glow", "Electric chroma highlights and luminous bloom", 3, false),
    ANALOG_TAPE("Analog Tape", "Tape look: color bleed, light noise and a drifting tracking line", 4, true),
    SCANLINE_TUBE("Scanline Tube", "Old TV: scanlines, a phosphor mask and a soft glow", 5, false),
    RETRO_PIXEL("Retro Pixel", "Big pixels and fewer colors, like an 8-bit game", 6, true)
}

enum class UpscaleEngineMode(val displayName: String) {
    LEGACY_V1("Standard V1"),
    PRO_V2("Pro V2")
}

enum class HardwareTier(
    val displayName: String,
    val description: String,
    val maxWidth: Int,
    val maxHeight: Int,
    val restoreStrength: Float,
    val lineDarkening: Float,
    val denoiseStrength: Float,
    val wideReach: Boolean,
    val diagonalSamples: Boolean
) {
    LITE("Lite", "Low GPU usage (5 samples/px, up to 1080p)", 1920, 1080, 0.45f, 0.20f, 0.15f, false, false),
    STANDARD("Standard", "Balanced clarity and speed (up to 1440p)", 2560, 1440, 0.70f, 0.42f, 0.25f, false, false),
    FLAGSHIP("Flagship", "Full 9-sample 4K pipeline for high-end GPUs", 3840, 2160, 0.92f, 0.65f, 0.30f, true, true)
}

enum class UpscaleQualityProfile(
    val displayName: String,
    val description: String,
    val defaultMaxWidth: Int,
    val defaultMaxHeight: Int,
    val restoreStrength: Float,
    val lineDarkening: Float,
    val denoiseStrength: Float,
    val wideReach: Boolean,
    val diagonalSamples: Boolean
) {
    FAST("Fast", "Lightest: 5 samples per pixel, for older phones and TV boxes", 1920, 1080, 0.45f, 0.22f, 0.18f, false, false),
    BALANCED("Balanced", "Clear lines at low cost; good on most phones", 2560, 1440, 0.68f, 0.42f, 0.28f, false, false),
    SHARP("Sharp", "Stronger restore with diagonal samples (up to 4K)", 3840, 2160, 0.82f, 0.58f, 0.34f, false, true),
    ULTRA_4K("Ultra 4K", "Strongest 4K restore and line darkening; needs a recent GPU", 3840, 2160, 0.96f, 0.78f, 0.40f, true, true),
    CUSTOM("Custom", "Your own strength, lines, denoise and reach", 3840, 2160, 0.80f, 0.50f, 0.30f, true, true)
}

enum class UpscaleEnhanceStyle(
    val displayName: String,
    val description: String,
    val shaderIndex: Int
) {
    CRISP_EDGE("Crisp Edge", "Restore detail. Best for clean sources", 0),
    DE_BLUR("De-blur", "Tighten soft or blurry upscaled frames", 1),
    CLEAN_DENOISE("Clean Denoise", "Smooth grain and blocks while keeping lines. For compressed sources", 2),
    GHIBLI_SOFT("Ghibli Blur", "Painterly soft-focus halation and warm anime glow", 3)
}

enum class MaxUpscaleResolution(
    val displayName: String,
    val maxWidth: Int,
    val maxHeight: Int
) {
    FHD_1080P("1080p", 1920, 1080),
    QHD_1440P("1440p", 2560, 1440),
    UHD_4K("4K UHD", 3840, 2160)
}

/**
 * Anime4K Shader Preset Modes (GLSL line reconstruction, super-resolution & Ghibli painterly blur).
 */
enum class Anime4KShaderMode(val displayName: String, val subtitle: String) {
    OFF("Off", "Native source frame"),
    MODE_A("Mode A", "Restore & crisp upscale"),
    MODE_B("Mode B", "Soft blur removal"),
    MODE_C("Mode C", "Heavy artifact cleanup"),
    MODE_AA("Mode A+A", "High-order dual restore"),
    GHIBLI_STYLE("Ghibli Style", "Soft painterly blur & glow"),
    MODE_BB("Mode B+B", "Double deblur + sharpen"),
    MODE_CA("Mode C+A", "Deblock + clean edge")
}

enum class Anime4KPerfTier(val displayName: String) {
    MID_RANGE("Mid-range GPU"),
    HIGH_END("High-end GPU")
}

enum class ScalerAlgorithmOption(val keyName: String) {
    SPLINE36("spline36"),
    EWA_LANCZOSSHARP("ewa_lanczossharp"),
    BICUBIC("bicubic"),
    MITCHELL("mitchell"),
    BILINEAR("bilinear"),
    HERMITE("hermite")
}

enum class DitherDepthOption(val keyName: String) {
    AUTO("auto"),
    BIT_8("8"),
    BIT_10("10"),
    OFF("no")
}

enum class ToneMappingOption(val keyName: String) {
    AUTO("auto"),
    CLIP("clip"),
    MOBIUS("mobius"),
    REINHARD("reinhard"),
    HABLE("hable"),
    BT_2390("bt.2390"),
    SPLINE("spline")
}

data class EffectiveUpscaleParams(
    val upscaleEnabled: Boolean,
    val runRestorePass: Boolean,
    val restoreStrength: Float,
    val lineDarkening: Float,
    val denoiseStrength: Float,
    val debandStrength: Float = 0f,
    val temporalDither: Boolean = false,
    val wideReach: Boolean,
    val diagonalSamples: Boolean,
    val styleShaderIndex: Int,
    val iterations: Int,
    val edgeThreshold: Float,
    val detailRange: Float,
    val targetMaxWidth: Int,
    val targetMaxHeight: Int,
    val bicubicUpsample: Boolean,
    val samplesPerPixel: Int
)

data class VideoUpscaleSettings(
    val picturePreset: PictureTonePreset = PictureTonePreset.STANDARD,
    val depthPercent: Int = 0,
    val contrast: Float = 1.00f,
    val brightness: Int = 0,
    val saturation: Float = 1.00f,
    val gamma: Float = 1.00f,
    val hueDegrees: Int = 0,
    val colorFilter: ColorLookFilter = ColorLookFilter.OFF,
    val upscaleEnabled: Boolean = false,
    val maxResolution: MaxUpscaleResolution = MaxUpscaleResolution.UHD_4K,
    val stylizeLook: StylizeLookPreset = StylizeLookPreset.CLEAN,
    val pixelBlockSizePx: Int = 12,
    val passes: Int = 1,
    val edgeThresholdPercent: Int = 20,
    val detailRangePercent: Int = 30,
    val filmGrainPercent: Int = 0,
    val engineMode: UpscaleEngineMode = UpscaleEngineMode.PRO_V2,
    val hardwareTier: HardwareTier = HardwareTier.STANDARD,
    val qualityProfile: UpscaleQualityProfile = UpscaleQualityProfile.ULTRA_4K,
    val enhanceStyle: UpscaleEnhanceStyle = UpscaleEnhanceStyle.CRISP_EDGE,
    val customRestorePercent: Int = 85,
    val customLineDarkeningPercent: Int = 60,
    val customDenoisePercent: Int = 35,
    val customWideReach: Boolean = true,
    val customDiagonalSamples: Boolean = true,
    // Anime4K + Visual Tuning controls (from Color & Shaders Horizontal Bar)
    val anime4kInstalled: Boolean = true,
    val anime4kMode: Anime4KShaderMode = Anime4KShaderMode.OFF,
    val anime4kIntensityPercent: Int = 85,
    val anime4kPerfTier: Anime4KPerfTier = Anime4KPerfTier.HIGH_END,
    val experimentalTuning: Boolean = true,
    val debandingEnabled: Boolean = true,
    val debandingPasses: Int = 2,
    val debandingSensitivity: Int = 64,
    val lumaScaler: ScalerAlgorithmOption = ScalerAlgorithmOption.SPLINE36,
    val chromaScaler: ScalerAlgorithmOption = ScalerAlgorithmOption.SPLINE36,
    val downscaler: ScalerAlgorithmOption = ScalerAlgorithmOption.MITCHELL,
    val sigmoidUpscaling: Boolean = true,
    val correctDownscaling: Boolean = true,
    val temporalDither: Boolean = true,
    val ditherDepth: DitherDepthOption = DitherDepthOption.AUTO,
    val toneMapping: ToneMappingOption = ToneMappingOption.AUTO
) {
    val isPassthrough: Boolean
        get() = !upscaleEnabled &&
            anime4kMode == Anime4KShaderMode.OFF &&
            picturePreset == PictureTonePreset.STANDARD &&
            depthPercent == 0 &&
            abs(contrast - 1.0f) < 0.005f &&
            brightness == 0 &&
            abs(saturation - 1.0f) < 0.005f &&
            abs(gamma - 1.0f) < 0.005f &&
            hueDegrees == 0 &&
            colorFilter == ColorLookFilter.OFF &&
            filmGrainPercent == 0

    val needsContinuousAnimation: Boolean
        get() = filmGrainPercent > 0 ||
            (upscaleEnabled && stylizeLook == StylizeLookPreset.ANALOG_TAPE)

    fun effectiveParams(): EffectiveUpscaleParams {
        val active = upscaleEnabled || anime4kMode != Anime4KShaderMode.OFF
        if (!active) {
            return EffectiveUpscaleParams(
                upscaleEnabled = false,
                runRestorePass = false,
                restoreStrength = 0f,
                lineDarkening = 0f,
                denoiseStrength = 0f,
                wideReach = false,
                diagonalSamples = false,
                styleShaderIndex = 0,
                iterations = 0,
                edgeThreshold = edgeThresholdPercent / 100f,
                detailRange = detailRangePercent / 100f,
                targetMaxWidth = 0,
                targetMaxHeight = 0,
                bicubicUpsample = false,
                samplesPerPixel = 1
            )
        }

        val runRestore = !stylizeLook.replacesRestorePass
        val intensity = (anime4kIntensityPercent.coerceIn(10, 100) / 100f)
        val effDeband = if (debandingEnabled) {
            (debandingSensitivity.coerceIn(16, 128) / 128f * 0.85f).coerceIn(0f, 1f)
        } else {
            0f
        }

        // When Anime4K shader mode is chosen, drive the single-pass fused GLSL kernel directly
        // so it applies immediately at 60fps with zero double-pass frame drops.
        if (anime4kMode != Anime4KShaderMode.OFF) {
            val (restore, lineDark, denoise, wide, diag, styleIdx) = when (anime4kMode) {
                Anime4KShaderMode.MODE_A -> ShaderModeSpec(0.90f * intensity, 0.58f * intensity, 0.26f * intensity, false, true, 0)
                Anime4KShaderMode.MODE_B -> ShaderModeSpec(0.78f * intensity, 0.46f * intensity, 0.44f * intensity, true, true, 1)
                Anime4KShaderMode.MODE_C -> ShaderModeSpec(0.66f * intensity, 0.36f * intensity, 0.82f * intensity, false, true, 2)
                Anime4KShaderMode.MODE_AA -> ShaderModeSpec(1.00f * intensity, 0.76f * intensity, 0.30f * intensity, true, true, 0)
                Anime4KShaderMode.GHIBLI_STYLE -> ShaderModeSpec(0.90f * intensity, 0.26f * intensity, 0.84f * intensity, true, true, 3)
                Anime4KShaderMode.MODE_BB -> ShaderModeSpec(0.90f * intensity, 0.56f * intensity, 0.50f * intensity, true, true, 1)
                Anime4KShaderMode.MODE_CA -> ShaderModeSpec(0.82f * intensity, 0.52f * intensity, 0.76f * intensity, true, true, 2)
                Anime4KShaderMode.OFF -> ShaderModeSpec(0f, 0f, 0f, false, false, 0)
            }
            val tierCapW = if (anime4kPerfTier == Anime4KPerfTier.MID_RANGE) 1920 else maxResolution.maxWidth
            val tierCapH = if (anime4kPerfTier == Anime4KPerfTier.MID_RANGE) 1080 else maxResolution.maxHeight
            return EffectiveUpscaleParams(
                upscaleEnabled = true,
                runRestorePass = runRestore,
                restoreStrength = restore.coerceIn(0f, 1f),
                lineDarkening = lineDark.coerceIn(0f, 1f),
                denoiseStrength = denoise.coerceIn(0f, 1f),
                debandStrength = effDeband,
                temporalDither = temporalDither && debandingEnabled,
                wideReach = wide,
                diagonalSamples = diag,
                styleShaderIndex = styleIdx,
                iterations = 1,
                edgeThreshold = (edgeThresholdPercent / 100f).coerceIn(0f, 1f),
                detailRange = (detailRangePercent / 100f).coerceIn(0.05f, 1f),
                targetMaxWidth = tierCapW,
                targetMaxHeight = tierCapH,
                bicubicUpsample = true,
                samplesPerPixel = if (diag) 9 else 5
            )
        }

        val baseRestore: Float
        val baseLineDark: Float
        val baseDenoise: Float
        val baseWide: Boolean
        val baseDiag: Boolean
        val profileMaxW: Int
        val profileMaxH: Int

        if (engineMode == UpscaleEngineMode.LEGACY_V1) {
            baseRestore = hardwareTier.restoreStrength
            baseLineDark = hardwareTier.lineDarkening
            baseDenoise = hardwareTier.denoiseStrength
            baseWide = hardwareTier.wideReach
            baseDiag = hardwareTier.diagonalSamples
            profileMaxW = hardwareTier.maxWidth
            profileMaxH = hardwareTier.maxHeight
        } else {
            when (qualityProfile) {
                UpscaleQualityProfile.CUSTOM -> {
                    baseRestore = customRestorePercent / 100f
                    baseLineDark = customLineDarkeningPercent / 100f
                    baseDenoise = customDenoisePercent / 100f
                    baseWide = customWideReach
                    baseDiag = customDiagonalSamples
                    profileMaxW = maxResolution.maxWidth
                    profileMaxH = maxResolution.maxHeight
                }
                else -> {
                    baseRestore = qualityProfile.restoreStrength
                    baseLineDark = qualityProfile.lineDarkening
                    baseDenoise = qualityProfile.denoiseStrength
                    baseWide = qualityProfile.wideReach
                    baseDiag = qualityProfile.diagonalSamples
                    profileMaxW = qualityProfile.defaultMaxWidth
                    profileMaxH = qualityProfile.defaultMaxHeight
                }
            }
        }

        val resolvedMaxW = minOf(
            maxResolution.maxWidth,
            maxOf(
                profileMaxW,
                maxResolution.maxWidth.takeIf { qualityProfile == UpscaleQualityProfile.ULTRA_4K || qualityProfile == UpscaleQualityProfile.CUSTOM } ?: profileMaxW
            )
        )
        val resolvedMaxH = minOf(
            maxResolution.maxHeight,
            maxOf(
                profileMaxH,
                maxResolution.maxHeight.takeIf { qualityProfile == UpscaleQualityProfile.ULTRA_4K || qualityProfile == UpscaleQualityProfile.CUSTOM } ?: profileMaxH
            )
        )
        val bicubic = !(engineMode == UpscaleEngineMode.LEGACY_V1 && hardwareTier == HardwareTier.LITE) &&
            !(engineMode == UpscaleEngineMode.PRO_V2 && qualityProfile == UpscaleQualityProfile.FAST)

        return EffectiveUpscaleParams(
            upscaleEnabled = true,
            runRestorePass = runRestore,
            restoreStrength = (baseRestore * intensity).coerceIn(0f, 1f),
            lineDarkening = (baseLineDark * intensity).coerceIn(0f, 1f),
            denoiseStrength = (baseDenoise * intensity).coerceIn(0f, 1f),
            debandStrength = effDeband,
            temporalDither = temporalDither && debandingEnabled,
            wideReach = baseWide,
            diagonalSamples = baseDiag,
            styleShaderIndex = enhanceStyle.shaderIndex,
            iterations = passes.coerceIn(1, 2),
            edgeThreshold = (edgeThresholdPercent / 100f).coerceIn(0f, 1f),
            detailRange = (detailRangePercent / 100f).coerceIn(0.05f, 1f),
            targetMaxWidth = resolvedMaxW,
            targetMaxHeight = resolvedMaxH,
            bicubicUpsample = bicubic,
            samplesPerPixel = if (baseDiag) 9 else 5
        )
    }

    fun applyPicturePreset(preset: PictureTonePreset): VideoUpscaleSettings {
        if (preset == PictureTonePreset.CUSTOM) return copy(picturePreset = PictureTonePreset.CUSTOM)
        return copy(
            picturePreset = preset,
            depthPercent = preset.depthPercent,
            contrast = preset.contrast,
            brightness = preset.brightness,
            saturation = preset.saturation,
            gamma = preset.gamma,
            hueDegrees = preset.hueDegrees
        )
    }

    fun activeSummaryLine(srcWidth: Int, srcHeight: Int, outWidth: Int, outHeight: Int): String {
        if (!upscaleEnabled && anime4kMode == Anime4KShaderMode.OFF) return "Off"
        val eff = effectiveParams()
        val parts = mutableListOf<String>()
        if (anime4kMode != Anime4KShaderMode.OFF) {
            parts += "Anime4K ${anime4kMode.displayName}"
        } else if (engineMode == UpscaleEngineMode.LEGACY_V1) {
            parts += "Standard V1 · ${hardwareTier.displayName}"
        } else {
            parts += "${qualityProfile.displayName} · ${enhanceStyle.displayName}"
        }
        parts += "${eff.samplesPerPixel} samples/px"
        if (debandingEnabled) parts += "Deband"
        if (srcWidth > 0 && srcHeight > 0 && outWidth > 0 && outHeight > 0) {
            parts += "${srcHeight}p → ${outHeight}p"
        } else {
            parts += "Up to ${maxResolution.displayName}"
        }
        return "Active: " + parts.joinToString(" · ")
    }

    fun shortControlBadge(): String {
        if (isPassthrough) return "Off"
        if (anime4kMode != Anime4KShaderMode.OFF) return "${anime4kMode.displayName} · ${anime4kIntensityPercent}%"
        if (!upscaleEnabled) {
            return if (picturePreset != PictureTonePreset.STANDARD) picturePreset.displayName else "Tuned"
        }
        return "${qualityProfile.displayName} · ${maxResolution.displayName}"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("picturePreset", picturePreset.name)
        put("depthPercent", depthPercent)
        put("contrast", contrast.toDouble())
        put("brightness", brightness)
        put("saturation", saturation.toDouble())
        put("gamma", gamma.toDouble())
        put("hueDegrees", hueDegrees)
        put("colorFilter", colorFilter.name)
        put("upscaleEnabled", upscaleEnabled)
        put("maxResolution", maxResolution.name)
        put("stylizeLook", stylizeLook.name)
        put("pixelBlockSizePx", pixelBlockSizePx)
        put("passes", passes)
        put("edgeThresholdPercent", edgeThresholdPercent)
        put("detailRangePercent", detailRangePercent)
        put("filmGrainPercent", filmGrainPercent)
        put("engineMode", engineMode.name)
        put("hardwareTier", hardwareTier.name)
        put("qualityProfile", qualityProfile.name)
        put("enhanceStyle", enhanceStyle.name)
        put("customRestorePercent", customRestorePercent)
        put("customLineDarkeningPercent", customLineDarkeningPercent)
        put("customDenoisePercent", customDenoisePercent)
        put("customWideReach", customWideReach)
        put("customDiagonalSamples", customDiagonalSamples)
        put("anime4kInstalled", anime4kInstalled)
        put("anime4kMode", anime4kMode.name)
        put("anime4kIntensityPercent", anime4kIntensityPercent)
        put("anime4kPerfTier", anime4kPerfTier.name)
        put("experimentalTuning", experimentalTuning)
        put("debandingEnabled", debandingEnabled)
        put("debandingPasses", debandingPasses)
        put("debandingSensitivity", debandingSensitivity)
        put("lumaScaler", lumaScaler.name)
        put("chromaScaler", chromaScaler.name)
        put("downscaler", downscaler.name)
        put("sigmoidUpscaling", sigmoidUpscaling)
        put("correctDownscaling", correctDownscaling)
        put("temporalDither", temporalDither)
        put("ditherDepth", ditherDepth.name)
        put("toneMapping", toneMapping.name)
    }

    private data class ShaderModeSpec(
        val restore: Float,
        val lineDark: Float,
        val denoise: Float,
        val wideReach: Boolean,
        val diagonalSamples: Boolean,
        val styleIndex: Int
    )

    companion object {
        val DEFAULT = VideoUpscaleSettings()

        fun fromJson(obj: JSONObject?): VideoUpscaleSettings {
            if (obj == null) return DEFAULT
            return VideoUpscaleSettings(
                picturePreset = enumOrDefault(obj.optString("picturePreset"), PictureTonePreset.STANDARD),
                depthPercent = obj.optInt("depthPercent", 0).coerceIn(0, 100),
                contrast = obj.optDouble("contrast", 1.0).toFloat().coerceIn(0.50f, 2.00f),
                brightness = obj.optInt("brightness", 0).coerceIn(-50, 50),
                saturation = obj.optDouble("saturation", 1.0).toFloat().coerceIn(0.00f, 2.00f),
                gamma = obj.optDouble("gamma", 1.0).toFloat().coerceIn(0.50f, 2.00f),
                hueDegrees = obj.optInt("hueDegrees", 0).coerceIn(-180, 180),
                colorFilter = enumOrDefault(obj.optString("colorFilter"), ColorLookFilter.OFF),
                upscaleEnabled = obj.optBoolean("upscaleEnabled", false),
                maxResolution = enumOrDefault(obj.optString("maxResolution"), MaxUpscaleResolution.UHD_4K),
                stylizeLook = enumOrDefault(obj.optString("stylizeLook"), StylizeLookPreset.CLEAN),
                pixelBlockSizePx = obj.optInt("pixelBlockSizePx", 12).coerceIn(2, 32),
                passes = obj.optInt("passes", 1).coerceIn(1, 2),
                edgeThresholdPercent = obj.optInt("edgeThresholdPercent", 20).coerceIn(0, 100),
                detailRangePercent = obj.optInt("detailRangePercent", 30).coerceIn(0, 100),
                filmGrainPercent = obj.optInt("filmGrainPercent", 0).coerceIn(0, 100),
                engineMode = enumOrDefault(obj.optString("engineMode"), UpscaleEngineMode.PRO_V2),
                hardwareTier = enumOrDefault(obj.optString("hardwareTier"), HardwareTier.STANDARD),
                qualityProfile = enumOrDefault(obj.optString("qualityProfile"), UpscaleQualityProfile.ULTRA_4K),
                enhanceStyle = enumOrDefault(obj.optString("enhanceStyle"), UpscaleEnhanceStyle.CRISP_EDGE),
                customRestorePercent = obj.optInt("customRestorePercent", 85).coerceIn(0, 100),
                customLineDarkeningPercent = obj.optInt("customLineDarkeningPercent", 60).coerceIn(0, 100),
                customDenoisePercent = obj.optInt("customDenoisePercent", 35).coerceIn(0, 100),
                customWideReach = obj.optBoolean("customWideReach", true),
                customDiagonalSamples = obj.optBoolean("customDiagonalSamples", true),
                anime4kInstalled = obj.optBoolean("anime4kInstalled", true),
                anime4kMode = enumOrDefault(obj.optString("anime4kMode"), Anime4KShaderMode.OFF),
                anime4kIntensityPercent = obj.optInt("anime4kIntensityPercent", 85).coerceIn(10, 100),
                anime4kPerfTier = enumOrDefault(obj.optString("anime4kPerfTier"), Anime4KPerfTier.HIGH_END),
                experimentalTuning = obj.optBoolean("experimentalTuning", true),
                debandingEnabled = obj.optBoolean("debandingEnabled", true),
                debandingPasses = obj.optInt("debandingPasses", 2).coerceIn(1, 4),
                debandingSensitivity = obj.optInt("debandingSensitivity", 64).coerceIn(16, 128),
                lumaScaler = enumOrDefault(obj.optString("lumaScaler"), ScalerAlgorithmOption.SPLINE36),
                chromaScaler = enumOrDefault(obj.optString("chromaScaler"), ScalerAlgorithmOption.SPLINE36),
                downscaler = enumOrDefault(obj.optString("downscaler"), ScalerAlgorithmOption.MITCHELL),
                sigmoidUpscaling = obj.optBoolean("sigmoidUpscaling", true),
                correctDownscaling = obj.optBoolean("correctDownscaling", true),
                temporalDither = obj.optBoolean("temporalDither", true),
                ditherDepth = enumOrDefault(obj.optString("ditherDepth"), DitherDepthOption.AUTO),
                toneMapping = enumOrDefault(obj.optString("toneMapping"), ToneMappingOption.AUTO)
            )
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, fallback: T): T {
            if (name.isNullOrBlank()) return fallback
            return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
        }

        fun round2(value: Float): Float = (value * 100f).roundToInt() / 100f
    }
}

data class UpscaleScopeState(
    val mediaId: String = "",
    val thisTitleOnly: Boolean = false,
    val settings: VideoUpscaleSettings = VideoUpscaleSettings.DEFAULT
)
