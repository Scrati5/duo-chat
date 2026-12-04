shader_type sky;

uniform vec3 zenith : source_color = vec3(0.25, 0.5, 0.9);
uniform vec3 horizon : source_color = vec3(0.7, 0.82, 0.95);
uniform vec3 ground : source_color = vec3(0.3, 0.32, 0.35);
uniform vec3 sun_dir = vec3(0.0, 1.0, 0.0);
uniform vec3 sun_color : source_color = vec3(1.0, 0.9, 0.7);
uniform float night = 0.0;
uniform float glow = 0.0;

float h3(highp vec3 p) { highp vec3 q = fract(p * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yxz + 33.33); return fract((q.x + q.y) * q.z); }

void sky() {
	vec3 d = EYEDIR;
	float y = d.y;
	vec3 col = mix(horizon, zenith, pow(clamp(y, 0.0, 1.0), 0.55));
	col = mix(col, ground, smoothstep(0.0, -0.25, y));
	float sd = dot(d, normalize(sun_dir));
	// sunset glow around sun near horizon
	col += sun_color * glow * pow(max(sd, 0.0), 6.0) * (1.0 - clamp(y * 2.0, 0.0, 1.0)) * 0.8;
	if (!AT_CUBEMAP_PASS) {
		col += sun_color * smoothstep(0.9993, 0.9997, sd) * 6.0 * (1.0 - night);
		col += sun_color * pow(max(sd, 0.0), 300.0) * 1.5 * (1.0 - night);
		// moon
		float md = dot(d, -normalize(sun_dir));
		float moon = smoothstep(0.9988, 0.9992, md);
		col = mix(col, vec3(0.85, 0.88, 0.95) * 1.2, moon * night);
		col += vec3(0.4, 0.5, 0.7) * pow(max(md, 0.0), 80.0) * 0.25 * night;
		// stars
		vec3 sp = floor(d * 260.0);
		float s = h3(sp);
		float star = step(0.9965, s) * smoothstep(0.0, 0.25, y);
		col += vec3(0.9, 0.92, 1.0) * star * night * (0.5 + 0.5 * h3(sp + 3.0));
	}
	COLOR = col;
}
