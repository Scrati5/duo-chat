shader_type spatial;
render_mode cull_back, diffuse_burley, specular_schlick_ggx;

varying vec3 wpos;
varying vec3 lnorm;

float h3(vec3 p) {
	p = fract(p * 0.3183099 + vec3(0.1, 0.17, 0.13));
	p *= 17.0;
	return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float vnoise(vec3 p) {
	vec3 i = floor(p);
	vec3 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(h3(i), h3(i + vec3(1,0,0)), f.x), mix(h3(i + vec3(0,1,0)), h3(i + vec3(1,1,0)), f.x), f.y),
		mix(mix(h3(i + vec3(0,0,1)), h3(i + vec3(1,0,1)), f.x), mix(h3(i + vec3(0,1,1)), h3(i + vec3(1,1,1)), f.x), f.y), f.z);
}
vec3 lin(vec3 c) { return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878); }

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	lnorm = NORMAL;
}

void fragment() {
	vec3 base = lin(COLOR.rgb);
	int pat = int(UV2.x + 0.5);
	float emit = UV2.y;
	vec2 uv = UV;
	vec3 sp = wpos - lnorm * 0.01;
	float n1 = vnoise(sp * 7.0);
	float n2 = vnoise(sp * 2.3);
	float rough = 0.88;
	vec3 em = vec3(0.0);
	// soft bevel at block edges gives the chunky-tile look
	vec2 e = min(uv, 1.0 - uv);
	float edge = min(e.x, e.y);
	float bevel = smoothstep(0.0, 0.07, edge);
	if (pat == 1) {
		base *= 0.86 + 0.24 * n2;
		base = mix(base, base * vec3(1.08, 1.12, 0.8), step(0.72, n1) * 0.6);
	} else if (pat == 2 || pat == 13) {
		vec3 band = pat == 2 ? lin(vec3(0.40, 0.66, 0.28)) : lin(vec3(0.94, 0.96, 0.99));
		float edgeL = 0.22 + 0.1 * vnoise(vec3(sp.x * 6.0 + sp.z * 6.0, 0.0, 0.0));
		base *= 0.9 + 0.15 * n1;
		base = mix(base, band * (0.9 + 0.12 * n2), step(uv.y, edgeL));
	} else if (pat == 14) {
		base *= 0.96 + 0.06 * n1;
		rough = 0.45;
	} else if (pat == 3) {
		float d = length(uv - 0.5);
		base *= 0.85 + 0.12 * sin(d * 46.0);
		base = mix(base, lin(COLOR.rgb) * 0.45, smoothstep(0.42, 0.46, max(abs(uv.x-0.5), abs(uv.y-0.5))));
	} else if (pat == 4) {
		float s = vnoise(vec3((sp.x + sp.z) * 9.0, sp.y * 1.2, 0.0));
		base *= 0.72 + 0.4 * s;
	} else if (pat == 5) {
		float row = floor(uv.y * 4.0);
		float f = fract(uv.y * 4.0);
		base *= 0.9 + 0.16 * h3(vec3(row, floor(sp.x + sp.z), floor(sp.y)));
		base *= mix(0.6, 1.0, smoothstep(0.0, 0.08, f) * smoothstep(1.0, 0.92, f));
		base *= 0.93 + 0.1 * vnoise(vec3(uv.x * 20.0, row * 3.0, 0.0));
	} else if (pat == 6) {
		float row = floor(uv.y * 4.0);
		float bx = fract(uv.x * 2.0 + mod(row, 2.0) * 0.5);
		float by = fract(uv.y * 4.0);
		float m = step(0.08, bx) * step(0.12, by);
		base = mix(lin(vec3(0.75, 0.72, 0.68)), base * (0.9 + 0.2 * h3(vec3(row, floor(uv.x * 2.0 + mod(row, 2.0) * 0.5), floor(sp.y)))), m);
	} else if (pat == 7) {
		float lv = vnoise(sp * 3.1);
		base *= 0.72 + 0.32 * lv + 0.12 * n2;
		base = mix(base, base * vec3(1.15, 1.2, 0.85), step(0.78, lv) * 0.5);
		bevel = mix(1.0, bevel, 0.5);
	} else if (pat == 8) {
		vec2 g = abs(fract(uv * 3.0) - 0.5);
		base *= mix(0.65, 1.0, step(0.06, 0.5 - max(g.x, g.y)));
	} else if (pat == 9) {
		vec2 c = abs(uv - vec2(0.5, 0.62));
		float hole = step(c.x, 0.22) * step(c.y, 0.18);
		base = mix(base * (0.9 + 0.2 * n1), lin(vec3(1.0, 0.45, 0.1)), hole);
		em = lin(vec3(1.0, 0.4, 0.08)) * hole * (1.6 + 0.6 * sin(TIME * 5.0 + n1 * 6.0));
	} else if (pat >= 10 && pat <= 12) {
		base *= 0.88 + 0.24 * n2;
		vec3 oc = pat == 10 ? vec3(0.88, 0.40, 0.16) : (pat == 11 ? vec3(0.85, 0.69, 0.55) : vec3(0.43, 0.91, 1.0));
		float s = step(0.66, vnoise(sp * 4.3)) * step(0.35, n1);
		base = mix(base, lin(oc) * (0.85 + 0.3 * n1), s);
		if (pat == 12) em = lin(oc) * s * 1.4;
		if (pat == 11) rough = mix(rough, 0.35, s);
	} else if (pat == 15) {
		base *= 0.78 + 0.3 * vnoise(vec3((uv.x + uv.y) * 30.0, 0.0, floor(sp.y) * 3.0));
	} else if (pat == 16) {
		base *= 0.8 + 0.25 * step(0.5, fract((uv.x) * 4.0));
		base = mix(base, lin(vec3(0.95, 0.92, 0.75)), step(0.93, h3(floor(sp * 8.0))));
	} else if (pat == 17) {
		base *= 0.82 + 0.3 * n2 * (0.7 + 0.3 * n1);
	} else if (pat == 18) {
		base *= 0.88 + 0.22 * h3(floor(sp * 16.0));
	} else {
		base *= 0.92 + 0.14 * n1;
	}
	base *= mix(0.78, 1.0, bevel);
	float occ = COLOR.a;
	ALBEDO = base * (0.3 + 0.7 * occ);
	AO = occ;
	AO_LIGHT_AFFECT = 0.35;
	ROUGHNESS = rough;
	SPECULAR = 0.25;
	EMISSION = em + base * emit * 2.5;
}
