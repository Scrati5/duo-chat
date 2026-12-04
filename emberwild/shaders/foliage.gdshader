shader_type spatial;
render_mode cull_disabled, diffuse_lambert_wrap, specular_disabled;

varying vec3 wpos;
varying flat int kind;

float h1(float x) { return fract(sin(x * 127.1) * 43758.5453); }
vec3 lin(vec3 c) { return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878); }

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	kind = int(UV2.x + 0.5);
	if (kind != 23) {
		float sway = (1.0 - UV.y);
		VERTEX.x += sin(TIME * 1.7 + wpos.x * 0.6 + wpos.z * 0.4) * 0.07 * sway;
		VERTEX.z += cos(TIME * 1.3 + wpos.z * 0.5) * 0.05 * sway;
	}
}

void fragment() {
	vec2 uv = UV;
	float y = 1.0 - uv.y;
	float x = uv.x;
	vec3 col = lin(COLOR.rgb);
	float a = 0.0;
	if (kind == 30) { // tall grass blades
		float cell = floor(x * 5.0);
		float fx = fract(x * 5.0) - 0.5 + sin(y * 3.0 + cell) * 0.12 * y;
		float hgt = 0.55 + 0.45 * h1(cell + floor(wpos.x) * 3.1 + floor(wpos.z));
		a = step(abs(fx), (1.0 - y / hgt) * 0.32) * step(y, hgt);
		col *= 0.65 + 0.5 * y;
	} else if (kind == 31 || kind == 32) { // flowers
		float stem = step(abs(x - 0.5), 0.035) * step(y, 0.62);
		vec2 lf = vec2(abs(x - 0.5) - 0.12, y - 0.25);
		float leaf = step(length(lf * vec2(1.0, 2.2)), 0.1);
		float d = length(vec2(x - 0.5, y - 0.7));
		float ang = atan(y - 0.7, x - 0.5);
		float petal = step(d, 0.13 + 0.06 * cos(ang * 5.0));
		float center = step(d, 0.05);
		a = max(max(stem, leaf), petal);
		vec3 g = lin(vec3(0.3, 0.6, 0.25));
		col = mix(g, col, petal);
		col = mix(col, lin(vec3(1.0, 0.9, 0.5)), center);
	} else if (kind == 33) { // berry bush
		vec2 p = vec2(x - 0.5, y - 0.38);
		float r = 0.4 + 0.06 * sin(atan(p.y, p.x) * 7.0);
		a = step(length(p * vec2(1.0, 1.1)), r);
		col *= 0.75 + 0.4 * h1(floor(x * 9.0) + floor(y * 9.0) * 9.0);
		vec2 b = fract(uv * 5.0) - 0.5;
		float berry = step(length(b), 0.16) * step(0.55, h1(floor(uv.x * 5.0) * 7.0 + floor(uv.y * 5.0)));
		col = mix(col, lin(vec3(0.42, 0.18, 0.62)), berry);
	} else if (kind == 34) { // dry bush twigs
		float dx = abs(x - 0.5);
		a = max(step(abs(dx - y * 0.42), 0.03), step(abs(dx - y * 0.16), 0.025)) * step(y, 0.85);
		a = max(a, step(dx, 0.03) * step(y, 0.35));
	} else if (kind == 23) { // glass: frame + glints
		vec2 e = min(uv, 1.0 - uv);
		float edge = min(e.x, e.y);
		float glint = step(abs(uv.x + uv.y - 0.7), 0.025) + step(abs(uv.x + uv.y - 0.85), 0.012);
		a = max(step(edge, 0.07), glint);
		col = mix(lin(vec3(0.85, 0.95, 1.0)), lin(vec3(0.7, 0.8, 0.86)), step(edge, 0.07));
	} else {
		a = 1.0;
	}
	ALBEDO = col * (0.35 + 0.65 * COLOR.a);
	ALPHA = a;
	ALPHA_SCISSOR_THRESHOLD = 0.5;
	ROUGHNESS = 0.9;
	if (kind != 23) {
		BACKLIGHT = col * 0.35;
	}
}
