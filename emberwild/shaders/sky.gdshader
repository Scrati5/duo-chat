shader_type sky;

// Atmospheric-style sky with forward (Mie) sun scattering and lit, drifting cloud layer.

uniform vec3 zenith : source_color = vec3(0.25, 0.5, 0.9);
uniform vec3 horizon : source_color = vec3(0.7, 0.82, 0.95);
uniform vec3 ground : source_color = vec3(0.3, 0.32, 0.35);
uniform vec3 sun_dir = vec3(0.0, 1.0, 0.0);
uniform vec3 sun_color : source_color = vec3(1.0, 0.9, 0.7);
uniform vec3 cloud_tint : source_color = vec3(1.0);
uniform float night = 0.0;
uniform float glow = 0.0;
uniform float coverage = 0.48;
uniform bool hq = true;

float h3(highp vec3 p) { highp vec3 q = fract(p * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yxz + 33.33); return fract((q.x + q.y) * q.z); }
float h2(highp vec2 p) { return h3(vec3(p, 1.7)); }
float vn(highp vec2 p) {
	highp vec2 i = floor(p); highp vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
float fbm(highp vec2 p) {
	float s = 0.0, a = 0.5;
	for (int i = 0; i < 5; i++) { s += a * vn(p); p = p * 2.02 + vec2(5.3, 1.7); a *= 0.5; }
	return s;
}

void sky() {
	vec3 d = EYEDIR;
	vec3 sd3 = normalize(sun_dir);
	float y = d.y;
	float hy = clamp(y, 0.0, 1.0);
	// Rayleigh-ish gradient: thick bright horizon band, deep zenith
	vec3 col = mix(horizon, zenith, pow(hy, 0.42));
	col = mix(col, horizon * 1.08, exp(-hy * 14.0) * 0.5);
	col = mix(col, ground, smoothstep(0.0, -0.3, y));
	float sd = dot(d, sd3);
	float day = 1.0 - night;
	// Mie forward scattering halo + warm sunset band
	col += sun_color * pow(max(sd, 0.0), 8.0) * 0.32 * day;
	col += sun_color * pow(max(sd, 0.0), 64.0) * 0.6 * day;
	col += sun_color * glow * pow(max(sd, 0.0), 3.0) * exp(-hy * 5.0) * 0.9;
	if (!AT_CUBEMAP_PASS) {
		col += sun_color * smoothstep(0.9994, 0.9998, sd) * 8.0 * day;
		float md = dot(d, -sd3);
		col = mix(col, vec3(0.86, 0.89, 0.96) * 1.3, smoothstep(0.9989, 0.9993, md) * night);
		col += vec3(0.35, 0.45, 0.7) * pow(max(md, 0.0), 60.0) * 0.3 * night;
		vec3 sp = floor(d * 300.0);
		float star = step(0.9972, h3(sp)) * smoothstep(0.02, 0.3, y);
		col += vec3(0.9, 0.93, 1.0) * star * night * (0.4 + 0.6 * h3(sp + 3.0));
		// Clouds: project onto a high plane, fbm density, cheap self-shadow toward the sun
		if (y > 0.015) {
			highp vec2 uv = d.xz / (y + 0.08) * 1.1 + vec2(TIME * 0.006, TIME * 0.0025);
			float den = fbm(uv * 1.3);
			float c = smoothstep(coverage, coverage + 0.22, den);
			if (c > 0.001) {
				float den2 = fbm(uv * 1.3 + sd3.xz * 0.12);
				float lit = clamp(0.55 + (den - den2) * 4.0, 0.0, 1.0);
				vec3 cl = mix(cloud_tint * 0.55, cloud_tint * 1.08, lit);
				cl += sun_color * pow(max(sd, 0.0), 6.0) * 0.6 * day * (1.0 - c * 0.5);
				if (hq) {
					// thick cores darken (beer-lambert), thin sunward edges glow (silver lining), base takes horizon colour
					float thick = smoothstep(coverage + 0.1, coverage + 0.45, den);
					cl *= 1.0 - thick * 0.35;
					cl += sun_color * (1.0 - c) * pow(max(sd, 0.0), 10.0) * 1.4 * day;
					cl = mix(cl, horizon * 1.05, (1.0 - lit) * 0.25);
				}
				float fade = smoothstep(0.015, 0.22, y);
				col = mix(col, cl, c * fade * 0.92);
			}
			if (hq) {
				// high wispy cirrus streaks
				highp vec2 cu = d.xz / (y + 0.04) * 0.35 + vec2(TIME * 0.003, 0.0);
				float ci = fbm(vec2(cu.x * 0.6, cu.y * 3.0) + 11.0);
				float cir = smoothstep(0.58, 0.8, ci) * smoothstep(0.03, 0.35, y) * 0.35;
				col = mix(col, cloud_tint * 1.05 + sun_color * pow(max(sd, 0.0), 4.0) * 0.3 * day, cir * (1.0 - c));
			}
		}
	}
	COLOR = col;
}
