package io.github.fernbyte2.pomora.ui.glass

/*
 * 胶囊玻璃的折射着色器（AGSL）。
 *
 * 移植自 HyperModifier 的 GlassRefractionShader（其注释说明算法参考了
 * Kyant0/AndroidLiquidGlass，Apache-2.0）。做法：用圆角矩形 SDF 算出每个像素
 * 距离边缘的深度，边缘附近当作一个环形透镜把采样坐标往里推一点，于是边缘看起来
 * 像有厚度的玻璃；再叠一层边缘高光与轻微色散。不额外添加逐像素噪点，避免夜间
 * 纯黑背景上出现类似马赛克的彩色颗粒。
 *
 * 为什么需要它：只用 blur() 时，胶囊只是一层糊掉的半透明色块，背后滚动的文字会在
 * 边缘留下半清晰的残影，肉眼看到的就是「文字在玻璃后面闪烁」。补上折射 + 边缘
 * 高光之后，边缘变成明确的玻璃轮廓，中间的文字被彻底糊掉，观感稳定得多。
 */

internal const val GlassRefractionShaderKey = "pomora_glass_capsule_lens_v2_no_noise"

internal const val GlassRefractionShader = """
    uniform shader source;
    uniform float2 content_origin;
    uniform float2 content_size;
    uniform float corner_radius;
    uniform float refraction_height;
    uniform float refraction_amount;
    uniform float depth_effect;
    uniform float chromatic_aberration;
    uniform float highlight_width;
    uniform float highlight_alpha;
    uniform float highlight_gray;

    float roundedRectSdf(float2 coord, float2 halfSize, float radius) {
        float2 corner = abs(coord) - (halfSize - float2(radius));
        float outside = length(max(corner, float2(0.0))) - radius;
        float inside = min(max(corner.x, corner.y), 0.0);
        return outside + inside;
    }

    float2 roundedRectGradient(float2 coord, float2 halfSize, float radius) {
        float2 corner = abs(coord) - (halfSize - float2(radius));
        if (corner.x >= 0.0 || corner.y >= 0.0) {
            return sign(coord) * normalize(max(corner, float2(0.0)) + float2(0.0001));
        }
        float horizontal = step(corner.y, corner.x);
        return sign(coord) * float2(horizontal, 1.0 - horizontal);
    }

    float circularLens(float x) {
        x = clamp(x, 0.0, 1.0);
        return 1.0 - sqrt(max(1.0 - x * x, 0.0));
    }

    half4 main(float2 position) {
        float2 halfSize = content_size * 0.5;
        float2 center = content_origin + halfSize;
        float2 centered = position - center;
        float radius = clamp(corner_radius, 0.0, min(halfSize.x, halfSize.y));
        float signedDistance = roundedRectSdf(centered, halfSize, radius);
        float innerDepth = max(-signedDistance, 0.0);
        float lensProgress = 1.0 - innerDepth / max(refraction_height, 0.001);
        float lens = circularLens(lensProgress);

        float gradientRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
        float2 normal = roundedRectGradient(centered, halfSize, gradientRadius);
        float2 radial = centered / max(length(centered), 0.001);
        normal = normalize(normal + radial * depth_effect + float2(0.0001));

        float2 sampleMin = content_origin + float2(0.5);
        float2 sampleMax = content_origin + content_size - float2(0.5);
        float2 refractedPosition = clamp(
            position - normal * refraction_amount * lens,
            sampleMin,
            sampleMax
        );
        float2 dispersion = normal * chromatic_aberration * lens;
        half4 color = source.eval(refractedPosition);
        if (chromatic_aberration > 0.001) {
            half4 redSample = source.eval(clamp(refractedPosition - dispersion, sampleMin, sampleMax));
            half4 blueSample = source.eval(clamp(refractedPosition + dispersion, sampleMin, sampleMax));
            color.r = redSample.r;
            color.b = blueSample.b;
        }

        float edgeWidth = max(0.5, highlight_width);
        float rim = 1.0 - smoothstep(0.0, edgeWidth, innerDepth);
        float2 lightDirection = normalize(float2(-0.58, -0.82));
        float directional = pow(abs(dot(normal, lightDirection)), 4.0);
        float edgeLight = highlight_alpha * rim * (0.30 + directional * 0.70);
        color.rgb = mix(color.rgb, half3(highlight_gray), half(edgeLight));

        return color;
    }
"""
