shader_type spatial;
render_mode cull_back, diffuse_burley, specular_schlick_ggx;

// Procedural "realistic" surface materials. World-space so neighbouring blocks blend seamlessly.

global uniform float gfx_quality;
varying highp vec3 wpos;
varying vec3 wnorm;

float h3(highp vec3 p) {
	highp vec3 q = fract(p * vec3(0.1031, 0.1030, 0.0973));
	q += dot(q, q.yxz + 33.33);
	return fract((q.x + q.y) * q.z);
}
float vnoise(highp vec3 p) {
	highp vec3 i = floor(p);
	highp vec3 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	return mix(mix(mix(h3(i), h3(i + vec3(1,0,0)), f.x), mix(h3(i + vec3(0,1,0)), h3(i + vec3(1,1,0)), f.x), f.y),
		mix(mix(h3(i + vec3(0,0,1)), h3(i + vec3(1,0,1)), f.x), mix(h3(i + vec3(0,1,1)), h3(i + vec3(1,1,1)), f.x), f.y), f.z);
}
float fbm(highp vec3 p) {
	float a = 0.5, s = 0.0;
	for (int i = 0; i < 3; i++) { s += a * vnoise(p); p = p * 2.03 + vec3(1.7, 9.2, 3.1); a *= 0.5; }
	return s;
}
float fbm2(highp vec3 p) {
	return vnoise(p) * 0.6 + vnoise(p * 2.1 + 3.3) * 0.4;
}
vec3 lin(vec3 c) { return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878); }

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	wnorm = normalize((MODEL_MATRIX * vec4(NORMAL, 0.0)).xyz);
}

vec3 grass_col(highp vec3 sp, float detail) {
	vec3 ga = lin(vec3(0.31, 0.46, 0.17));
	vec3 gb = lin(vec3(0.58, 0.57, 0.28));
	vec3 gc = lin(vec3(0.2, 0.34, 0.13));
	float large = fbm(sp * 0.07);
	float mid = fbm(sp * 0.6);
	float fine = vnoise(sp * vec3(9.0, 3.0, 9.0));
	vec3 g = mix(mix(gc, ga, smoothstep(0.3, 0.6, large)), gb, smoothstep(0.55, 0.8, mid) * 0.7);
	return g * (0.82 + 0.3 * fine * detail + 0.1 * (1.0 - detail));
}

// Height-field bump: returns world-space normal perturbation.
vec3 bump(highp vec3 p, vec3 n, float freq, float strength) {
	float e = 0.06;
	float h0 = fbm2(p * freq);
	vec3 g = vec3(fbm2((p + vec3(e,0,0)) * freq) - h0, fbm2((p + vec3(0,e,0)) * freq) - h0, fbm2((p + vec3(0,0,e)) * freq) - h0) / e;
	g -= dot(g, n) * n;
	return normalize(n - g * strength);
}

void fragment() {
	vec3 base = lin(COLOR.rgb);
	int pat = int(UV2.x + 0.5);
	bool natpat = pat == 1 || pat == 2 || pat == 13 || pat == 14 || pat == 17 || pat == 18 || pat == 19 || pat == 20 || pat == 10 || pat == 11 || pat == 21;
	float gw = UV2.y;  // natural tops: share of turf around this corner (biome blending)
	float emit = natpat ? 0.0 : UV2.y;
	vec2 uv = UV;
	highp vec3 sp = wpos - wnorm * 0.01;
	float dist = length(VERTEX);
	float hq = step(0.5, gfx_quality);
	float uq = step(1.5, gfx_quality);
	float detail = 1.0 - smoothstep(mix(14.0, 22.0, hq), mix(40.0, 64.0, hq), dist);
	vec3 n = normalize(wnorm);
	float rough = 0.9;
	float spec = 0.3;
	vec3 em = vec3(0.0);
	float bevel = 1.0;
	float bumpf = 0.0;
	float bumps = 0.0;
	float cover_out = 0.0;
	vec3 grass_a = lin(vec3(0.31, 0.46, 0.17));
	vec3 grass_b = lin(vec3(0.58, 0.57, 0.28));
	vec3 grass_c = lin(vec3(0.2, 0.34, 0.13));
	vec3 dirt_c = lin(vec3(0.42, 0.31, 0.21));
	vec3 rock_c = lin(vec3(0.47, 0.47, 0.46));
	if (pat == 1 || pat == 2 || pat == 13 || pat == 14 || pat == 19) {
		// grass / snow / dirt with slope-aware blending
		float large = fbm(sp * 0.07);
		float mid = fbm(sp * 0.6);
		float fine = vnoise(sp * vec3(9.0, 3.0, 9.0));
		vec3 grass = mix(mix(grass_c, grass_a, smoothstep(0.3, 0.6, large)), grass_b, smoothstep(0.55, 0.8, mid) * 0.7);
		grass *= 0.82 + 0.3 * fine * detail + 0.1 * (1.0 - detail);
		float clump = vnoise(sp * 2.5);
		vec3 dirt = base * (0.75 + 0.45 * fbm(sp * 3.0));
		dirt = mix(dirt, lin(vec3(0.55, 0.5, 0.45)), step(0.82, vnoise(sp * 6.0)) * 0.6 * detail);
		float slope = n.y;
		vec3 top;
		if (pat == 13 || pat == 14) {
			top = lin(vec3(0.92, 0.94, 0.97)) * (0.93 + 0.08 * mid);
			top += vec3(0.6) * step(0.985, h3(floor(sp * 40.0))) * detail;
			rough = 0.55;
		} else {
			top = grass;
		}
		float cover = smoothstep(0.42, 0.72, slope + (clump - 0.5) * 0.35);
		if (pat == 2 || pat == 13) cover = max(cover, step(uv.y, 0.1 + 0.12 * clump));
		if (pat == 19) cover = 0.0;
		if (pat == 1 || pat == 14) cover = max(cover, 0.85);
		if (pat == 1) cover *= smoothstep(0.35, 0.65, gw + (fbm(sp * 1.3) - 0.5) * 0.7);
		base = mix(dirt, top, cover);
		cover_out = (pat == 13 || pat == 14) ? 0.0 : cover;
		bumpf = cover > 0.5 ? 5.0 : 3.0;
		bumps = 0.12;
	} else if (pat == 17 || (pat >= 10 && pat <= 12)) {
		// rock: strata + cracks + lichen
		vec3 rc = base;
		float strata = fbm(vec3(sp.x * 0.3, sp.y * 2.5, sp.z * 0.3));
		float blot = fbm(sp * 1.2);
		base = rc * (0.7 + 0.45 * strata) * (0.85 + 0.25 * blot);
		float crack = smoothstep(0.03, 0.0, abs(vnoise(sp * 1.7) - 0.5));
		base *= 1.0 - crack * 0.45 * detail;
		if (n.y > 0.5) base = mix(base, lin(vec3(0.42, 0.5, 0.33)), smoothstep(0.62, 0.8, fbm(sp * 0.8)) * 0.5);
		bumpf = 2.2; bumps = 0.35;
		rough = 0.8;
		if (pat >= 10 && pat <= 12) {
			vec3 oc = pat == 10 ? vec3(0.88, 0.40, 0.16) : (pat == 11 ? vec3(0.85, 0.69, 0.55) : vec3(0.43, 0.91, 1.0));
			float s = step(0.68, vnoise(sp * 4.3)) * step(0.4, vnoise(sp * 9.0));
			base = mix(base, lin(oc) * (0.8 + 0.4 * blot), s);
			if (pat == 12) em = lin(oc) * s * 1.6;
			if (pat == 11) { rough = mix(rough, 0.3, s); }
		}
	} else if (pat == 18) {
		// sand: wind ripples + grain sparkle
		float rip = sin(dot(sp.xz, vec2(0.8, 0.6)) * 7.0 + fbm(sp * 0.8) * 6.0) * 0.5 + 0.5;
		base *= 0.88 + 0.1 * rip * smoothstep(0.5, 0.9, n.y) + 0.12 * vnoise(sp * 18.0) * detail;
		base *= 0.92 + 0.15 * fbm(sp * 0.15);
		spec = 0.45;
		bumpf = 6.0; bumps = 0.08;
	} else if (pat == 20) {
		float pebble = vnoise(sp * 7.0);
		base *= 0.6 + 0.6 * pebble * pebble + 0.15 * h3(floor(sp * 7.0));
		bumpf = 7.0; bumps = 0.4;
	} else if (pat == 21) {
		// coral: knobbly polyps with pores and lighter tips
		float cells = vnoise(sp * 5.0);
		float pores = smoothstep(0.6, 0.72, vnoise(sp * 13.0 + 3.0));
		base *= 0.7 + 0.5 * cells;
		base = mix(base, base * 1.35 + vec3(0.05), smoothstep(0.7, 0.9, fbm(sp * 2.0)) * step(0.4, n.y));
		base *= 1.0 - pores * 0.5 * detail;
		bumpf = 7.0; bumps = 0.45;
		rough = 0.65;
	} else if (pat == 22) {
		// glowshell: pearly spiral bands
		float a = atan(sp.z - floor(sp.z) - 0.5, sp.x - floor(sp.x) - 0.5);
		float band = sin(a * 3.0 + length(fract(sp.xz) - 0.5) * 30.0) * 0.5 + 0.5;
		base *= 0.85 + 0.25 * band;
		base += lin(vec3(0.15, 0.1, 0.2)) * band * 0.4;
		rough = 0.25; spec = 0.6;
	} else if (pat == 23) {
		// chest: planks with iron bands and a lock plate
		float row = floor(uv.y * 4.0);
		float f = fract(uv.y * 4.0);
		base *= 0.85 + 0.2 * h3(vec3(row, floor(sp.x + sp.z), floor(sp.y)));
		base *= mix(0.6, 1.0, smoothstep(0.0, 0.08, f) * smoothstep(1.0, 0.92, f));
		float bandv = step(abs(uv.x - 0.15), 0.05) + step(abs(uv.x - 0.85), 0.05) + step(abs(uv.y - 0.35), 0.04);
		vec3 iron = lin(vec3(0.42, 0.4, 0.36)) * (0.8 + 0.3 * vnoise(sp * 9.0));
		base = mix(base, iron, clamp(bandv, 0.0, 1.0));
		float lockp = step(abs(uv.x - 0.5), 0.08) * step(abs(uv.y - 0.42), 0.09) * step(n.y, 0.5);
		base = mix(base, lin(vec3(0.75, 0.62, 0.3)), lockp);
		rough = mix(0.85, 0.4, clamp(bandv + lockp, 0.0, 1.0));
		bevel = smoothstep(0.0, 0.05, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)));
	} else if (pat == 3) {
		float d = length(uv - 0.5);
		base *= 0.82 + 0.12 * sin(d * 52.0 + vnoise(sp * 4.0) * 3.0);
		base = mix(base, lin(COLOR.rgb) * 0.4, smoothstep(0.42, 0.5, d));
	} else if (pat == 4) {
		// bark: vertical fissures
		float ang = atan(sp.z - floor(sp.z) - 0.5, sp.x - floor(sp.x) - 0.5);
		float f = vnoise(vec3(ang * 3.0 + floor(sp.x) * 7.0, sp.y * 1.3, floor(sp.z) * 3.0));
		float fiss = smoothstep(0.45, 0.25, abs(f - 0.5) * 2.0);
		if (dot(base, vec3(0.33)) > 0.45) {
			// pale bark: smooth with thin dark horizontal marks
			float mark = step(0.78, vnoise(vec3(ang * 4.0, sp.y * 9.0, floor(sp.x) + floor(sp.z) * 3.0)));
			base *= (0.92 + 0.08 * vnoise(sp * 6.0)) * (1.0 - 0.7 * mark);
		} else {
			base *= 0.85 + 0.45 * (1.0 - fiss) * (0.8 + 0.2 * vnoise(sp * 8.0)) - 0.25 * fiss;
			if (gfx_quality > 0.5) {
				// fine vertical bark ridges and a little moss on the shaded side
				float ridge = vnoise(vec3(ang * 14.0, sp.y * 2.2, floor(sp.x) + floor(sp.z) * 5.0));
				base *= 0.78 + 0.4 * ridge;
				base = mix(base, lin(vec3(0.3, 0.42, 0.2)), smoothstep(0.55, 0.85, vnoise(sp * 2.0)) * smoothstep(0.2, -0.6, n.x) * 0.45);
			}
		}
		bumpf = 4.0; bumps = 0.3;
	} else if (pat == 5) {
		float row = floor(uv.y * 4.0);
		float f = fract(uv.y * 4.0);
		base *= 0.88 + 0.16 * h3(vec3(row, floor(sp.x + sp.z), floor(sp.y)));
		base *= mix(0.55, 1.0, smoothstep(0.0, 0.06, f) * smoothstep(1.0, 0.94, f));
		base *= 0.9 + 0.14 * vnoise(vec3(uv.x * 30.0, row * 3.0, 0.0));
		bevel = smoothstep(0.0, 0.04, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)));
	} else if (pat == 6) {
		float row = floor(uv.y * 4.0);
		float bx = fract(uv.x * 2.0 + mod(row, 2.0) * 0.5);
		float by = fract(uv.y * 4.0);
		float m = smoothstep(0.04, 0.08, bx) * smoothstep(0.06, 0.12, by);
		base = mix(lin(vec3(0.62, 0.6, 0.56)), base * (0.85 + 0.25 * h3(vec3(row, floor(uv.x * 2.0 + mod(row, 2.0) * 0.5), floor(sp.y)))) * (0.9 + 0.2 * vnoise(sp * 12.0)), m);
		bumpf = 6.0; bumps = 0.15;
	} else if (pat == 8) {
		vec2 g = abs(fract(uv * 3.0) - 0.5);
		base *= mix(0.65, 1.0, step(0.06, 0.5 - max(g.x, g.y)));
	} else if (pat == 9) {
		vec2 c = abs(uv - vec2(0.5, 0.62));
		float hole = step(c.x, 0.22) * step(c.y, 0.18);
		base = mix(base * (0.85 + 0.25 * vnoise(sp * 5.0)), lin(vec3(1.0, 0.45, 0.1)), hole);
		em = lin(vec3(1.0, 0.4, 0.08)) * hole * (1.6 + 0.6 * sin(TIME * 5.0));
	} else if (pat == 15) {
		base *= 0.75 + 0.35 * vnoise(vec3((uv.x + uv.y) * 30.0, 0.0, floor(sp.y) * 3.0));
	} else if (pat == 16) {
		base *= 0.8 + 0.25 * step(0.5, fract(uv.x * 4.0));
		base = mix(base, lin(vec3(0.95, 0.92, 0.75)), step(0.93, h3(floor(sp * 8.0))));
	} else {
		base *= 0.9 + 0.15 * vnoise(sp * 5.0);
		bevel = smoothstep(0.0, 0.05, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)));
	}
	if (gw > 0.001 && (pat == 14 || pat == 17 || pat == 18 || pat == 19 || pat == 20 || pat == 10 || pat == 11)) {
		float gcov = smoothstep(0.35, 0.65, gw + (fbm(sp * 1.3) - 0.5) * 0.7) * smoothstep(0.3, 0.7, n.y);
		base = mix(base, grass_col(sp, detail), gcov);
		if (gcov > 0.5) { bumpf = 5.0; bumps = 0.12; }
	}
	base *= mix(0.8, 1.0, bevel);
	if (hq > 0.5 && natpat) {
		// Macro variation breaks repetition over large areas; distant ground picks up a soft sun-bleached tint.
		float macro = fbm(sp * 0.018 + 7.0);
		base *= 0.86 + 0.28 * macro;
		// Fine grit and blade streaks up close.
		if (detail > 0.01) {
			float grit = vnoise(sp * vec3(28.0, 6.0, 28.0));
			base *= 1.0 - (grit - 0.5) * 0.18 * detail;
			if (pat == 1 && cover_out > 0.5) {
				float streak = vnoise(vec3(sp.x * 34.0, sp.y, sp.z * 5.0)) * vnoise(vec3(sp.x * 5.0, sp.y, sp.z * 34.0));
				base *= 0.9 + 0.35 * streak * detail;
			}
		}
		// Wet shoreline: darker, glossy ground just above and below the waterline.
		float wet = (1.0 - smoothstep(40.6, 41.6 + vnoise(sp * 0.7) * 0.8, wpos.y)) * step(0.3, n.y);
		base *= 1.0 - wet * 0.38;
		rough = mix(rough, 0.18, wet);
		spec = mix(spec, 0.6, wet);
		if (pat == 17) { rough = mix(rough, 0.55, 0.5 * uq); spec = mix(spec, 0.45, uq); }
	}
	if (bumps > 0.0 && detail > 0.01) {
		float strength = bumps * detail * (1.0 + 0.6 * hq);
		vec3 bn = bump(sp, n, bumpf, strength);
		NORMAL = normalize((VIEW_MATRIX * vec4(bn, 0.0)).xyz);
		if (hq > 0.5) {
			// Cavity occlusion: crevices in the height field go darker, ridges catch light.
			float hgt = fbm2(sp * bumpf);
			base *= 1.0 - (0.5 - hgt) * 0.55 * strength * 2.0;
			if (uq > 0.5) {
				// second, finer octave of surface relief on Ultra
				vec3 bn2 = bump(sp + 3.7, bn, bumpf * 3.1, strength * 0.45);
				NORMAL = normalize((VIEW_MATRIX * vec4(bn2, 0.0)).xyz);
			}
		}
	}
	float occ = COLOR.a;
	ALBEDO = base * (0.35 + 0.65 * occ);
	AO = occ;
	AO_LIGHT_AFFECT = 0.4;
	ROUGHNESS = rough;
	SPECULAR = spec;
	EMISSION = em + base * emit * 2.5;
}
