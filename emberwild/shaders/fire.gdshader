shader_type spatial;
render_mode blend_add, unshaded, cull_disabled, depth_draw_never, shadows_disabled;

float h(highp vec2 p) { highp vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(highp vec2 p) {
	highp vec2 i = floor(p); highp vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(h(i), h(i + vec2(1, 0)), f.x), mix(h(i + vec2(0, 1)), h(i + vec2(1, 1)), f.x), f.y);
}
varying float phase;
void vertex() {
	phase = INSTANCE_CUSTOM.x * 10.0;
}
void fragment() {
	vec2 uv = UV;
	float y = 1.0 - uv.y;
	float t = TIME * 2.4 + phase;
	float n = vn(vec2(uv.x * 4.0, y * 3.0 - t * 1.6)) * 0.6 + vn(vec2(uv.x * 9.0, y * 7.0 - t * 2.7)) * 0.4;
	float shape = (1.0 - abs(uv.x - 0.5) * 2.2) - y * 1.05 + n * 0.55;
	float f = smoothstep(0.05, 0.45, shape);
	vec3 c = mix(vec3(1.0, 0.25, 0.03), vec3(1.0, 0.85, 0.35), smoothstep(0.3, 0.9, shape));
	ALBEDO = c * f * 2.2;
	ALPHA = f;
}
