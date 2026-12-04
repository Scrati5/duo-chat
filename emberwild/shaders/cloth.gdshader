shader_type spatial;
render_mode diffuse_burley;

uniform vec3 color_a : source_color = vec3(0.8, 0.3, 0.2);
uniform vec3 color_b : source_color = vec3(0.95, 0.9, 0.8);
uniform int pattern = 0;
uniform float scale = 6.0;
uniform float roughness_v = 0.85;

varying vec3 lpos;
void vertex() { lpos = VERTEX; }

void fragment() {
	vec2 uv = UV * vec2(scale, scale * 0.5);
	float m = 0.0;
	if (pattern == 1) { m = step(0.5, fract(uv.y * 1.5)); }
	else if (pattern == 2) { m = mod(floor(uv.x) + floor(uv.y), 2.0); }
	else if (pattern == 3) { m = step(length(fract(uv * 1.5) - 0.5), 0.22); }
	else if (pattern == 4) { m = smoothstep(0.0, 1.0, UV.y); }
	else if (pattern == 5) { m = step(0.5, fract(uv.y + abs(fract(uv.x) - 0.5))); }
	else if (pattern == 6) { m = step(0.5, fract(uv.x * 1.5)); }
	vec3 c = mix(color_a, color_b, m);
	// subtle fabric weave
	float weave = sin(UV.x * 400.0) * sin(UV.y * 400.0) * 0.03;
	ALBEDO = c * (0.97 + weave);
	ROUGHNESS = roughness_v;
}
