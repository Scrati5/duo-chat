shader_type spatial;
render_mode blend_mix, cull_disabled, depth_draw_opaque, specular_schlick_ggx;

uniform vec3 shallow : source_color = vec3(0.16, 0.55, 0.68);
uniform vec3 deep : source_color = vec3(0.04, 0.18, 0.34);

varying vec3 wpos;

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	if (NORMAL.y > 0.5) {
		VERTEX.y += (sin(TIME * 1.2 + wpos.x * 0.7) * cos(TIME * 0.9 + wpos.z * 0.6)) * 0.05 - 0.03;
	}
}

void fragment() {
	vec2 p = wpos.xz;
	float t = TIME;
	float dx = cos(p.x * 1.3 + t * 1.4) * 0.5 + cos(p.x * 3.1 - p.y * 1.7 + t * 2.1) * 0.25 + cos((p.x + p.y) * 6.0 + t * 3.0) * 0.08;
	float dz = cos(p.y * 1.1 + t * 1.1) * 0.5 + cos(p.y * 2.9 + p.x * 1.3 - t * 1.9) * 0.25 + cos((p.y - p.x) * 6.5 + t * 2.7) * 0.08;
	vec3 n_world = normalize(vec3(-dx * 0.12, 1.0, -dz * 0.12));
	if (abs(NORMAL.y) > 0.01 || true) {
		NORMAL = normalize(mix(NORMAL, (VIEW_MATRIX * vec4(n_world, 0.0)).xyz, 0.85));
	}
	float fres = pow(1.0 - clamp(dot(NORMAL, VIEW), 0.0, 1.0), 3.0);
	ALBEDO = mix(shallow, deep, 0.45 + 0.3 * fres);
	ALPHA = clamp(0.62 + fres * 0.35, 0.0, 0.95);
	ROUGHNESS = 0.04;
	METALLIC = 0.0;
	SPECULAR = 0.7;
	ALBEDO *= 0.4 + 0.6 * COLOR.a;
}
