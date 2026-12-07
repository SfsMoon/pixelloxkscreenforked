package my.github.MrxSiN.pixellockscreenevolved.clock.parts

import my.github.MrxSiN.pixellockscreenevolved.clock.ClockEffect

/**
 * The AGSL a [ShaderEffect] draws the time through, one source per preset
 * [ClockEffect], and the contract an uploaded shader is held to.
 *
 * Each runs as a `RenderEffect` over the time's own drawing, so it works for
 * every style: it reads the time through `content` and draws whatever it
 * returns in its place. The uniforms it may declare (all but `content` are
 * optional, and set only where declared):
 *
 * - `uniform shader content;` the time as the face draws it, premultiplied.
 * - `uniform shader photo;` the lock screen photo behind it, placed where it stands
 *   on screen, or transparent where there is none ([HAS_PHOTO] says which).
 * - `uniform float2 resolution;` the time's size in pixels.
 * - `uniform float time;` seconds since the effect started; declaring it redraws every frame.
 * - `uniform half4 tint;` the colour the face draws in, as red, green, blue and alpha.
 * - `uniform float hasPhoto;` 1 where `photo` holds the photo, else 0.
 *
 * `main(float2 p)` is given the pixel in the time's own coordinates and returns
 * a premultiplied colour. Kept free of Android so the sources can be checked
 * on the desk.
 */
object ClockShaders {

    const val CONTENT = "content"
    const val PHOTO = "photo"
    const val RESOLUTION = "resolution"
    const val TIME = "time"
    const val TINT = "tint"
    const val HAS_PHOTO = "hasPhoto"

    /** The source of [effect], or null for [ClockEffect.NONE] and [ClockEffect.CUSTOM], which bring their own. */
    fun source(effect: ClockEffect): String? = when (effect) {
        ClockEffect.NONE, ClockEffect.CUSTOM -> null
        ClockEffect.GLASS -> GLASS
        ClockEffect.HOLOGRAM -> HOLOGRAM
        ClockEffect.NEON -> NEON
        ClockEffect.CHROME -> CHROME
        ClockEffect.PHOSPHOR -> PHOSPHOR
    }

    /** Why [source] cannot be drawn as a clock's shader, or null where it declares what it must. */
    fun problemWith(source: String): String? = when {
        source.isBlank() -> "The file is empty."
        !Regex("""uniform\s+shader\s+$CONTENT\s*;""").containsMatchIn(source) -> "It must declare `uniform shader $CONTENT;`."
        !Regex("""\bmain\s*\(\s*float2\s+\w+\s*\)""").containsMatchIn(source) -> "It must have `half4 main(float2 p)`."
        else -> null
    }

    private const val HEADER = """
uniform shader content;
uniform shader photo;
uniform float2 resolution;
uniform float time;
uniform half4 tint;
uniform float hasPhoto;

half coverage(float2 p) { return content.eval(p).a; }

// The slope of the time's coverage at p, averaged over four widths up to 4 * width:
// steep on a stroke's bevel, flat inside it and outside.
float2 slope(float2 p, float width) {
    float2 g = float2(0.0);
    for (int i = 1; i <= 4; i++) {
        float r = width * float(i);
        g.x += coverage(p + float2(r, 0.0)) - coverage(p - float2(r, 0.0));
        g.y += coverage(p + float2(0.0, r)) - coverage(p - float2(0.0, r));
    }
    return g / 8.0;
}
"""

    /** The photo bent through each stroke's bevel, split a little by colour, lit at the edges. */
    private const val GLASS = HEADER + """
half4 main(float2 p) {
    half a = coverage(p);
    if (a <= 0.003) return half4(0.0);
    float bevel = max(resolution.y, 1.0) * 0.018;
    float2 g = slope(p, bevel);
    float2 bend = -g * bevel * 7.0;
    half3 body;
    if (hasPhoto > 0.5) {
        body = half3(
            photo.eval(p + bend * 1.08).r,
            photo.eval(p + bend).g,
            photo.eval(p + bend * 0.92).b);
        body = mix(body, tint.rgb, 0.10) * 1.06;
    } else {
        body = tint.rgb * 0.30;
    }
    float3 n = normalize(float3(g * 3.0, 1.0));
    float3 light = normalize(float3(-0.45, -0.75, 0.6));
    float spec = pow(max(dot(reflect(-light, n), float3(0.0, 0.0, 1.0)), 0.0), 28.0);
    float rim = clamp(length(g) * 2.2, 0.0, 1.0) * 0.28;
    half3 colour = clamp(body + half3(spec * 0.85 + rim), 0.0, 1.0);
    return half4(colour * a, a);
}
"""

    /** A rainbow sweeping across the strokes, split by colour at the edges and crossed by scan lines. */
    private const val HOLOGRAM = HEADER + """
half4 main(float2 p) {
    float2 uv = p / max(resolution, float2(1.0));
    half a = coverage(p);
    float split = max(resolution.y, 1.0) * 0.012;
    half ar = coverage(p + float2(split, 0.0));
    half ab = coverage(p - float2(split, 0.0));
    half alpha = max(a, max(ar, ab) * 0.65);
    if (alpha <= 0.003) return half4(0.0);
    float hue = fract(uv.x * 0.6 + uv.y * 0.4 + time * 0.12);
    half3 rainbow = 0.55 + 0.45 * cos(6.2831 * (hue + half3(0.0, 0.33, 0.67)));
    float scan = 0.8 + 0.2 * sin(p.y * 1.1 - time * 5.0);
    half3 lit = rainbow * scan;
    half3 colour = half3(lit.r * max(a, ar), lit.g * a, lit.b * max(a, ab));
    return half4(min(colour, half3(alpha)), alpha) * 0.94;
}
"""

    /** A white-hot core in a coloured glow that drifts between cyan and magenta and flickers faintly. */
    private const val NEON = HEADER + """
half4 main(float2 p) {
    half a = coverage(p);
    float reach = max(resolution.y, 1.0) * 0.016;
    float glow = 0.0;
    for (int i = 0; i < 12; i++) {
        float angle = 6.2831 * float(i) / 12.0;
        float2 dir = float2(cos(angle), sin(angle));
        glow += coverage(p + dir * reach) + coverage(p + dir * reach * 2.2) * 0.5 + coverage(p + dir * reach * 3.6) * 0.25;
    }
    glow /= 21.0;
    float flicker = 0.95 + 0.05 * sin(time * 13.0) * sin(time * 7.3);
    half3 neon = mix(half3(0.1, 0.9, 1.0), half3(1.0, 0.2, 0.8), 0.5 + 0.5 * sin(time * 0.4));
    half3 core = mix(neon, half3(1.0), 0.6);
    half outer = glow * (1.0 - a) * 1.4 * flicker;
    half alpha = clamp(a + outer, 0.0, 1.0);
    half3 colour = core * a + neon * outer;
    return half4(min(colour, half3(alpha)), alpha);
}
"""

    /**
     * An old vector monitor's phosphor: the time drawn only as its outlines, in one green, bent outward
     * like the glass of a CRT, glowing, crossed by scan lines with a faint bar rolling down and a
     * faint flicker.
     */
    private const val PHOSPHOR = HEADER + """
// How strongly q lies on the edge of a stroke: its coverage against its neighbours' at width w.
float edge(float2 q, float w) {
    half c = coverage(q);
    half around = (coverage(q + float2(w, 0.0)) + coverage(q - float2(w, 0.0))
        + coverage(q + float2(0.0, w)) + coverage(q - float2(0.0, w))) * 0.25;
    return clamp(abs(c - around) * 4.0, 0.0, 1.0);
}

half4 main(float2 p) {
    float2 res = max(resolution, float2(1.0));
    float2 uv = p / res - 0.5;
    // The CRT's glass: the picture bulges toward the middle.
    float2 bent = uv * (1.0 - 0.08 * dot(uv, uv));
    float2 q = (bent + 0.5) * res;
    float w = res.y * 0.01 + 1.0;
    float line = edge(q, w);
    float glow = 0.0;
    for (int i = 0; i < 8; i++) {
        float angle = 6.2831 * float(i) / 8.0;
        glow += edge(q + float2(cos(angle), sin(angle)) * w * 2.5, w);
    }
    glow = glow / 8.0;
    float scan = 0.72 + 0.28 * sin(p.y * 2.1);
    float roll = 1.0 + 0.18 * smoothstep(0.92, 1.0, fract(uv.y * 0.6 - time * 0.12));
    float flicker = 0.97 + 0.03 * sin(time * 9.0) * sin(time * 13.7);
    half3 phosphor = half3(0.25, 1.0, 0.45);
    half alpha = clamp((line + glow * 0.6) * scan * roll * flicker, 0.0, 1.0);
    half3 colour = mix(phosphor, half3(0.85, 1.0, 0.9), line * 0.4);
    return half4(colour * alpha, alpha);
}
"""

    /** Polished metal: bands of sky and ground reflected across the strokes, bent by their bevels. */
    private const val CHROME = HEADER + """
half4 main(float2 p) {
    half a = coverage(p);
    if (a <= 0.003) return half4(0.0);
    float bevel = max(resolution.y, 1.0) * 0.014;
    float2 g = slope(p, bevel);
    float3 n = normalize(float3(g * 4.0, 1.0));
    float y = p.y / max(resolution.y, 1.0) + n.y * 0.35;
    float band = 0.5 + 0.5 * sin(y * 8.0 + n.x * 2.5);
    half3 metal = mix(half3(0.22, 0.24, 0.28), half3(0.97, 0.98, 1.0), band);
    metal = mix(metal, half3(0.55, 0.45, 0.35), smoothstep(0.55, 0.9, y) * 0.35);
    float3 light = normalize(float3(-0.4, -0.8, 0.5));
    float spec = pow(max(dot(reflect(-light, n), float3(0.0, 0.0, 1.0)), 0.0), 40.0);
    half3 colour = clamp(metal + half3(spec), 0.0, 1.0);
    return half4(colour * a, a);
}
"""
}
