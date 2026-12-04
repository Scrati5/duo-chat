shader_type spatial;
render_mode blend_mix, unshaded, cull_disabled, depth_draw_never, shadows_disabled, fog_disabled;

uniform vec3 tint : source_color = vec3(1.0);
uniform float cover = 0.5;
varying highp vec3 wpos;
float h(highp vec2 p) { highp vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(highp vec2 p) {
	highp vec2 i = floor(p); highp vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(h(i), h(i + vec2(1, 0)), f.x), mix(h(i + vec2(0, 1)), h(i + vec2(1, 1)), f.x), f.y);
}
void vertex() { wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz; }
void fragment() {
	vec2 p = wpos.xz * 0.006 + vec2(TIME * 0.004, TIME * 0.0015);
	float n = vn(p) * 0.5 + vn(p * 2.1) * 0.3 + vn(p * 4.3) * 0.2;
	float c = smoothstep(cover, cover + 0.18, n);
	float dist = length(UV - 0.5) * 2.0;
	ALBEDO = tint * (0.85 + 0.15 * n);
	ALPHA = c * 0.85 * (1.0 - smoothstep(0.6, 1.0, dist));
}
