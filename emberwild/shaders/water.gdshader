shader_type spatial;
render_mode blend_mix, cull_disabled, depth_draw_opaque, specular_schlick_ggx;

global uniform vec4 sky_horizon;
global uniform vec4 sky_zenith;
global uniform float gfx_quality;
global uniform vec3 sun_dir_g;
uniform sampler2D screen_tex : hint_screen_texture, filter_linear_mipmap;

uniform vec3 shallow : source_color = vec3(0.12, 0.42, 0.45);
uniform vec3 deep : source_color = vec3(0.02, 0.1, 0.2);
uniform sampler2D depth_tex : hint_depth_texture, filter_linear;

varying highp vec3 wpos;

float h(highp vec2 p) { highp vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973)); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(highp vec2 p) {
	highp vec2 i = floor(p); highp vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
	return mix(mix(h(i), h(i + vec2(1, 0)), f.x), mix(h(i + vec2(0, 1)), h(i + vec2(1, 1)), f.x), f.y);
}

void vertex() {
	wpos = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
	if (NORMAL.y > 0.5) {
		VERTEX.y += (sin(TIME * 1.1 + wpos.x * 0.6) * cos(TIME * 0.8 + wpos.z * 0.5)) * 0.05 - 0.03;
	}
}

void fragment() {
	vec2 p = wpos.xz;
	float t = TIME;
	float dx = cos(p.x * 1.3 + t * 1.4) * 0.5 + cos(p.x * 3.1 - p.y * 1.7 + t * 2.1) * 0.25 + cos((p.x + p.y) * 7.0 + t * 3.0) * 0.1 + (vn(p * 3.0 + t * 0.8) - 0.5) * 0.4;
	float dz = cos(p.y * 1.1 + t * 1.1) * 0.5 + cos(p.y * 2.9 + p.x * 1.3 - t * 1.9) * 0.25 + cos((p.y - p.x) * 7.5 + t * 2.7) * 0.1 + (vn(p * 3.0 - t * 0.7 + 5.0) - 0.5) * 0.4;
	vec3 n_world = normalize(vec3(-dx * 0.1, 1.0, -dz * 0.1));
	NORMAL = normalize(mix(NORMAL, (VIEW_MATRIX * vec4(n_world, 0.0)).xyz, 0.9));
	// water depth behind this fragment
	float d = texture(depth_tex, SCREEN_UV).r;
	vec4 vpos = INV_PROJECTION_MATRIX * vec4(SCREEN_UV * 2.0 - 1.0, d, 1.0);
	vpos.xyz /= vpos.w;
	float thick = clamp(VERTEX.z - vpos.z, 0.0, 30.0);
	float depthf = 1.0 - exp(-thick * 0.35);
	float fres = pow(1.0 - clamp(dot(NORMAL, VIEW), 0.0, 1.0), 4.0);
	vec3 water = mix(shallow, deep, depthf);
	vec3 rdir = reflect(-normalize((INV_VIEW_MATRIX * vec4(VIEW, 0.0)).xyz), n_world);
	vec3 refl = mix(sky_horizon.rgb, sky_zenith.rgb, clamp(pow(max(rdir.y, 0.0), 0.5), 0.0, 1.0));
	float foam = (1.0 - smoothstep(0.0, 0.45, thick)) * step(0.45, vn(p * 6.0 + t * 0.6) + 0.25);
	if (gfx_quality > 0.5 && FRONT_FACING) {
		// Refraction: the bottom seen through the surface, bent by the waves and absorbed with depth.
		vec2 off = n_world.xz * 0.035 * (0.3 + depthf);
		vec3 under = textureLod(screen_tex, SCREEN_UV + off, 0.0).rgb;
		vec3 absorb = exp(-thick * vec3(0.45, 0.12, 0.08));
		vec3 body = mix(under * absorb * 1.1, water, smoothstep(0.0, 1.0, depthf * 0.9));
		vec3 col = mix(body, refl, clamp(fres * 0.9 + 0.04, 0.0, 0.9));
		// The surface colour is emitted (it is already "lit": refracted scene + sky reflection);
		// only foam and the sun's specular highlight come from real lighting.
		float sun_up = length(sun_dir_g);
		float glint = pow(max(dot(rdir, normalize(sun_dir_g + vec3(0.0, 0.0001, 0.0))), 0.0), 900.0) * sun_up;
		col += vec3(1.0, 0.92, 0.78) * glint * 2.5;
		EMISSION = col * (1.0 - foam * 0.8) * (0.55 + 0.45 * COLOR.a);
		ALBEDO = vec3(0.9, 0.95, 0.97) * foam * 0.8;
		ALPHA = 1.0;
	} else {
		vec3 col = mix(water, refl, clamp(fres * 0.85, 0.0, 0.85));
		col = mix(col, vec3(0.9, 0.95, 0.97), foam * 0.75);
		ALBEDO = col * (0.45 + 0.55 * COLOR.a);
		ALPHA = clamp(mix(0.35, 0.96, depthf) + fres * 0.3 + foam, 0.0, 0.97);
	}
	ROUGHNESS = mix(0.05, 0.4, foam);
	SPECULAR = gfx_quality > 0.5 ? 0.35 : 0.8;
}
