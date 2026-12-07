shader_type spatial;
render_mode cull_disabled, diffuse_lambert_wrap, specular_disabled;

global uniform float gfx_quality;
varying highp vec3 wpos;
varying flat int kind;
varying float rnd;

float h1(highp float x) { highp float q = fract(x * 0.1031); q *= q + 33.33; q *= q + q; return fract(q); }
float h2(highp vec2 p) { highp vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(highp vec2 p) {
	highp vec2 i = floor(p); highp vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
vec3 lin(vec3 c) { return c * (c * (c * 0.305306011 + 0.682171111) + 0.012522878); }

bool is_leaf(int k) { return k == 12 || k == 14 || k == 16; }

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	kind = int(UV2.x + 0.5);
	rnd = UV2.y;
	float gust = sin(TIME * 0.7 + wpos.x * 0.05 + wpos.z * 0.04) * 0.5 + 0.5;
	if (is_leaf(kind)) {
		VERTEX.x += sin(TIME * 1.6 + wpos.y * 0.9 + wpos.z * 0.7) * 0.05 * (0.5 + gust);
		VERTEX.y += cos(TIME * 2.1 + wpos.x * 0.8) * 0.025;
		VERTEX.z += sin(TIME * 1.3 + wpos.x * 0.6) * 0.04 * (0.5 + gust);
	} else if (kind >= 43 && kind <= 45) {
		// slow underwater swell; keyed to world height so stacked kelp stays joined
		float base_fix = kind == 44 ? 1.0 : (1.0 - UV.y);
		VERTEX.x += sin(TIME * 0.8 + wpos.y * 0.6 + wpos.x * 0.3) * 0.13 * base_fix;
		VERTEX.z += cos(TIME * 0.6 + wpos.y * 0.5 + wpos.z * 0.3) * 0.1 * base_fix;
	} else if (kind != 23 && kind != 53) {
		float sway = (1.0 - UV.y);
		sway *= sway;
		VERTEX.x += sin(TIME * 1.9 + wpos.x * 0.6 + wpos.z * 0.4) * (0.06 + 0.12 * gust) * sway;
		VERTEX.z += cos(TIME * 1.5 + wpos.z * 0.5) * (0.04 + 0.08 * gust) * sway;
	}
}

void fragment() {
	vec2 uv = UV;
	float y = 1.0 - uv.y;
	float x = uv.x;
	vec3 col = lin(COLOR.rgb);
	float a = 0.0;
	float rough = 0.85;
	vec3 back = vec3(0.0);
	if (is_leaf(kind)) {
		// clusters of small rotated leaves
		float dens = gfx_quality > 1.5 ? 1.45 : (gfx_quality > 0.5 ? 1.2 : 1.0);
		vec2 q = uv * (kind == 14 ? 7.0 : 5.0) * dens + rnd * 13.0;
		float acc = 0.0;
		float shade = 0.0;
		vec2 qb = floor(q - 0.5);
		for (int ox = 0; ox <= 1; ox++) {
			for (int oy = 0; oy <= 1; oy++) {
				vec2 cell = qb + vec2(float(ox), float(oy));
				vec2 c = cell + 0.25 + 0.5 * vec2(h2(cell), h2(cell + 7.1));
				float ang = h2(cell + 3.3) * 6.2831;
				vec2 d = q - c;
				d = mat2(vec2(cos(ang), sin(ang)), vec2(-sin(ang), cos(ang))) * d;
				float leaf = kind == 14 ? step(length(d * vec2(3.2, 0.7)), 0.55) : step(length(d * vec2(1.0, 1.9)), 0.62);
				if (leaf > acc) { shade = h2(cell + 1.9); }
				acc = max(acc, leaf);
			}
		}
		float edge = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
		a = acc * step(0.12 - vn(uv * 6.0 + rnd * 9.0) * 0.12, edge + 0.08);
		a = max(a, step(0.25, edge) * step(0.45, vn(uv * 9.0 + rnd * 4.0)));
		col *= 0.65 + 0.55 * shade;
		if (gfx_quality > 0.5) {
			// leaf midrib + darker inner canopy + yellow-green sun-facing tips
			col *= 0.8 + 0.3 * smoothstep(0.0, 1.0, edge * 2.5);
			col = mix(col, col * vec3(1.15, 1.2, 0.85), shade * shade * 0.5);
		}
		col = mix(col, col * vec3(1.25, 1.2, 0.7), step(0.85, shade) * 0.5);
		back = col * 0.55;
		rough = 0.6;
	} else if (kind == 30) { // tall grass: many thin blades, dark base to sunlit tips
		float cell = floor(x * 9.0);
		float fx = fract(x * 9.0) - 0.5 + sin(y * 2.5 + cell) * 0.18 * y;
		float hgt = 0.45 + 0.55 * h1(cell + rnd * 31.0);
		a = step(abs(fx), (1.0 - y / hgt) * 0.42) * step(y, hgt);
		vec3 tip = lin(vec3(0.62, 0.7, 0.32));
		col = mix(col * 0.62, mix(col, tip, h1(cell * 3.1)), smoothstep(0.0, 0.8, y));
		// wind waves rolling across the field: tips catch the light as gusts pass
		float wave = sin(dot(wpos.xz, vec2(0.13, 0.09)) - TIME * 1.6) * 0.5 + 0.5;
		col *= 1.0 + 0.22 * wave * wave * y;
		back = col * 0.5;
	} else if (kind == 43) { // seagrass: long ribbon blades
		float cell = floor(x * 6.0);
		float fx = fract(x * 6.0) - 0.5 + sin(y * 3.0 + cell * 1.7) * 0.22 * y;
		float hgt = 0.55 + 0.45 * h1(cell + rnd * 17.0);
		a = step(abs(fx), (1.0 - y / hgt * 0.7) * 0.26) * step(y, hgt);
		col = mix(col * 0.55, col * 1.25 + vec3(0.02, 0.05, 0.0), smoothstep(0.0, 0.9, y));
		back = col * 0.6;
	} else if (kind == 44) { // kelp: wavy ribbon stalk with gas bladders
		float fx = x - 0.5 + sin(uv.y * 6.2831 + rnd * 4.0) * 0.12;
		float wid = 0.13 + 0.06 * sin(uv.y * 12.566);
		a = step(abs(fx), wid);
		vec2 bl = vec2(fx - 0.2 * sign(sin(uv.y * 3.1416)), fract(uv.y * 2.0) - 0.5);
		float bladder = step(length(bl * vec2(1.0, 1.6)), 0.09);
		a = max(a, bladder);
		col *= 0.8 + 0.35 * smoothstep(wid, 0.0, abs(fx));
		col = mix(col, lin(vec3(0.62, 0.55, 0.22)), bladder * 0.7);
		back = col * 0.7;
	} else if (kind == 45) { // sea fan: lacy fan on a short stem
		vec2 p = vec2((x - 0.5) * 1.25, y - 0.08);
		float rr = length(p);
		float ang = atan(p.x, p.y);
		float inside = step(rr, 0.88) * step(0.0, p.y) * step(abs(ang), 1.25);
		float veins = step(abs(fract(ang * 3.5 + rr * 1.5) - 0.5), 0.12) + step(abs(fract(rr * 9.0) - 0.5), 0.1);
		a = inside * clamp(veins, 0.0, 1.0);
		a = max(a, step(abs(x - 0.5), 0.03) * step(y, 0.15));
		col *= 0.75 + 0.4 * rr;
		back = col * 0.7;
	} else if (kind == 52) { // fern: curved fronds with paired leaflets
		float curve = (y * y) * (rnd - 0.5) * 0.5;
		float dx = x - 0.5 - curve;
		float span = (1.0 - y) * 0.38 + 0.03;
		float leaflet = step(fract(y * 11.0 + abs(dx) * 4.0), 0.62);
		a = step(abs(dx), span) * leaflet * step(y, 0.97);
		a = max(a, step(abs(dx), 0.018) * step(y, 0.95));
		col = mix(col * 0.6, col * 1.15, smoothstep(0.0, 0.8, y));
		back = col * 0.6;
	} else if (kind == 53) { // redcap mushroom
		float stem = step(abs(x - 0.5), 0.07 + 0.02 * (1.0 - y)) * step(y, 0.62);
		vec2 cp = vec2((x - 0.5) / 0.44, (y - 0.6) / 0.3);
		float cap = step(length(cp), 1.0) * step(0.5, y);
		a = max(stem, cap);
		vec2 sp2 = fract(uv * vec2(6.0, 4.0)) - 0.5;
		float spot = step(length(sp2), 0.17) * step(0.5, h2(floor(uv * vec2(6.0, 4.0)) + rnd * 9.0));
		vec3 stemc = lin(vec3(0.92, 0.88, 0.78));
		col = mix(stemc, mix(col, lin(vec3(1.0, 0.97, 0.9)), spot), cap);
		back = col * 0.3;
		rough = 0.5;
	} else if (kind == 54) { // bluebell: arching stem with nodding bells
		float arc = (y - 0.2) * (y - 0.2) * 0.5;
		float stem = step(abs(x - 0.42 - arc), 0.022) * step(y, 0.9);
		float bells = 0.0;
		for (int i = 0; i < 4; i++) {
			float by = 0.5 + float(i) * 0.12;
			vec2 bp = vec2(x - (0.5 + (by - 0.2) * (by - 0.2) * 0.5) - 0.06, y - by + 0.05);
			bells = max(bells, step(length(bp * vec2(1.4, 1.0)), 0.06));
		}
		a = max(stem, bells);
		col = mix(lin(vec3(0.3, 0.5, 0.25)), col, bells);
		back = col * 0.4;
	} else if (kind == 55) { // reeds with brown seed heads
		float cell = floor(x * 4.0);
		float fx = fract(x * 4.0) - 0.5 + sin(y * 2.0 + cell) * 0.08 * y;
		float hgt = 0.75 + 0.25 * h1(cell + rnd * 11.0);
		float stalk = step(abs(fx), 0.05) * step(y, hgt);
		float head = step(abs(fx), 0.11) * step(hgt - 0.22, y) * step(y, hgt - 0.05);
		a = max(stalk, head);
		col = mix(col * (0.7 + 0.4 * y), lin(vec3(0.42, 0.28, 0.16)), head);
		back = col * 0.5;
	} else if (kind == 56) { // heather: low twiggy bush covered in tiny blooms
		vec2 p = vec2(x - 0.5, y);
		float dome = step(length(p * vec2(1.1, 1.2)), 0.55);
		float twig = step(0.42, vn(uv * 14.0 + rnd * 5.0));
		float bloom = step(0.62, vn(uv * 22.0 + rnd * 3.0));
		a = dome * max(twig, bloom);
		col = mix(lin(vec3(0.25, 0.35, 0.2)), col * (0.8 + 0.4 * y), bloom);
		back = col * 0.4;
	} else if (kind == 31 || kind == 32) {
		float stem = step(abs(x - 0.5 + sin(y * 4.0) * 0.02), 0.025) * step(y, 0.62);
		vec2 lf = vec2(abs(x - 0.5) - 0.12, y - 0.25);
		float leaf = step(length(lf * vec2(1.0, 2.4)), 0.1);
		float d = length(vec2(x - 0.5, y - 0.7));
		float ang = atan(y - 0.7, x - 0.5);
		float petal = step(d, 0.11 + 0.06 * cos(ang * 6.0));
		float center = step(d, 0.04);
		a = max(max(stem, leaf), petal);
		vec3 g = lin(vec3(0.25, 0.5, 0.2));
		col = mix(g, col * (0.8 + 0.4 * (1.0 - d * 5.0)), petal);
		col = mix(col, lin(vec3(1.0, 0.85, 0.35)), center);
		back = col * 0.4;
	} else if (kind == 33) {
		vec2 p = vec2(x - 0.5, y - 0.38);
		float r = 0.4 + 0.08 * vn(vec2(atan(p.y, p.x) * 2.0, 1.0)) ;
		vec2 q = uv * 8.0;
		float leafy = step(0.3, vn(q));
		a = step(length(p * vec2(1.0, 1.1)), r) * max(leafy, step(length(p), r * 0.6));
		col *= 0.6 + 0.6 * vn(q * 1.7);
		vec2 b = fract(uv * 6.0) - 0.5;
		float berry = step(length(b), 0.17) * step(0.6, h2(floor(uv * 6.0)));
		col = mix(col, lin(vec3(0.38, 0.14, 0.55)) * (0.8 + 0.4 * (0.5 - length(b))), berry);
		back = col * 0.4;
	} else if (kind == 34) {
		float dx = abs(x - 0.5);
		a = max(step(abs(dx - y * 0.42), 0.022), step(abs(dx - y * 0.16), 0.02)) * step(y, 0.85);
		a = max(a, step(dx, 0.025) * step(y, 0.35));
	} else if (kind == 23) {
		vec2 e = min(uv, 1.0 - uv);
		float edge = min(e.x, e.y);
		float glint = step(abs(uv.x + uv.y - 0.7), 0.025) + step(abs(uv.x + uv.y - 0.85), 0.012);
		a = max(step(edge, 0.07), glint);
		col = mix(lin(vec3(0.85, 0.95, 1.0)), lin(vec3(0.7, 0.8, 0.86)), step(edge, 0.07));
		rough = 0.1;
	} else {
		a = 1.0;
	}
	// Grass cards seen edge-on gave NaN/black lighting on the phone GPU. Bend the normal toward world-up
	// (stable, soft lighting like real grass) and keep it facing the camera side.
	vec3 up_v = normalize((VIEW_MATRIX * vec4(0.0, 1.0, 0.0, 0.0)).xyz);
	vec3 nf = NORMAL;  // already flipped for back faces by the engine
	float upw = is_leaf(kind) ? 0.35 : 0.8;
	vec3 nn = mix(nf, up_v, upw);
	NORMAL = dot(nn, nn) > 1e-4 ? normalize(nn) : up_v;
	ALBEDO = col * (0.4 + 0.6 * COLOR.a);
	ALPHA = a;
	ALPHA_SCISSOR_THRESHOLD = 0.5;
	ROUGHNESS = rough;
	SPECULAR = 0.25;
	BACKLIGHT = back;
}
