class_name DayNight
extends Node3D
## Sun/moon cycle, sky colours, fog, ambient, clouds.

const DAY_LENGTH := 1200.0   # seconds per full day

var time := 0.3   # 0 midnight, 0.25 sunrise, 0.5 noon, 0.75 sunset
var day := 1
var sun: DirectionalLight3D
var moon: DirectionalLight3D
var env: Environment
var sky_mat: ShaderMaterial
var clouds: MeshInstance3D
var cloud_mat: ShaderMaterial
var follow: Node3D
var fog_far := 120.0
var shadows := true
var _sky_t := 0.0

func setup(we: WorldEnvironment) -> void:
	env = Environment.new()
	env.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	sky_mat = ShaderMaterial.new()
	sky_mat.shader = load("res://shaders/sky.gdshader")
	sky.sky_material = sky_mat
	sky.radiance_size = Sky.RADIANCE_SIZE_32
	sky.process_mode = Sky.PROCESS_MODE_INCREMENTAL
	env.sky = sky
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.reflected_light_source = Environment.REFLECTION_SOURCE_DISABLED
	env.tonemap_mode = Environment.TONE_MAPPER_AGX
	env.tonemap_exposure = 1.3
	env.glow_enabled = true
	env.glow_intensity = 0.7
	env.glow_bloom = 0.04
	env.glow_hdr_threshold = 1.1
	env.fog_enabled = true
	env.fog_mode = Environment.FOG_MODE_DEPTH
	env.fog_depth_curve = 1.6
	env.fog_sky_affect = 0.0
	env.fog_sun_scatter = 0.35
	env.adjustment_enabled = true
	env.adjustment_saturation = 1.0
	env.adjustment_contrast = 1.06
	we.environment = env
	sun = DirectionalLight3D.new()
	sun.shadow_enabled = true
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_PARALLEL_2_SPLITS
	sun.directional_shadow_max_distance = 56.0
	sun.directional_shadow_split_1 = 0.22
	sun.directional_shadow_blend_splits = true
	sun.directional_shadow_fade_start = 0.75
	sun.shadow_bias = 0.03
	sun.shadow_normal_bias = 1.6
	sun.shadow_blur = 2.2
	add_child(sun)
	moon = DirectionalLight3D.new()
	moon.shadow_enabled = false
	moon.light_color = Color(0.55, 0.65, 0.95)
	add_child(moon)
	clouds = MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = Vector2(900, 900)
	clouds.mesh = pm
	cloud_mat = ShaderMaterial.new()
	cloud_mat.shader = load("res://shaders/clouds.gdshader")
	clouds.material_override = cloud_mat
	clouds.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(clouds)
	clouds.visible = false   # clouds now rendered in the sky shader

func set_view(dist_chunks: int) -> void:
	fog_far = dist_chunks * 16.0 - 8.0

var quality := 1

## 0 Balanced, 1 High, 2 Ultra.
func set_quality(q: int) -> void:
	quality = q
	env.adjustment_contrast = [1.06, 1.1, 1.12][q]
	env.adjustment_saturation = [1.0, 1.06, 1.08][q]
	env.fog_aerial_perspective = [0.0, 0.55, 0.7][q]
	env.fog_sun_scatter = [0.35, 0.55, 0.65][q]
	env.glow_intensity = [0.7, 0.8, 0.85][q]
	env.glow_bloom = [0.04, 0.06, 0.07][q]
	env.tonemap_exposure = [1.3, 1.18, 1.15][q]
	env.tonemap_white = [1.0, 1.2, 1.25][q]
	# Shadows: 2 cascades (fewer passes, more texels each), 32-bit depth (project setting) and generous
	# bias so phone GPUs don't speckle surfaces with self-shadowing ("acne").
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_PARALLEL_2_SPLITS
	sun.directional_shadow_max_distance = 48.0
	sun.directional_shadow_split_1 = 0.18
	sun.directional_shadow_blend_splits = true
	sun.directional_shadow_fade_start = 0.7
	sun.directional_shadow_pancake_size = 30.0
	sun.shadow_bias = 0.12
	sun.shadow_normal_bias = 3.2
	sun.shadow_blur = 1.8
	RenderingServer.directional_soft_shadow_filter_set_quality(RenderingServer.SHADOW_QUALITY_SOFT_MEDIUM if q == 2 else RenderingServer.SHADOW_QUALITY_SOFT_LOW)
	sky_mat.set_shader_parameter("hq", q >= 1)

func set_shadows(on: bool) -> void:
	shadows = on
	sun.shadow_enabled = on

func is_night() -> bool:
	return time < 0.22 or time > 0.79

func clock_text() -> String:
	var h := int(time * 24.0)
	var m := int(fmod(time * 24.0 * 60.0, 60.0))
	return "Day %d  %02d:%02d" % [day, h, m]

func _process(delta: float) -> void:
	time += delta / DAY_LENGTH
	if time >= 1.0:
		time -= 1.0
		day += 1
	var ang := (time - 0.25) * TAU          # 0 at sunrise, PI/2 at noon
	var elev := sin(ang)
	var sun_dir := Vector3(cos(ang), sin(ang), 0.35).normalized()   # direction TO the sun
	var daylight := smoothstep(-0.12, 0.25, elev)
	var dusk := clampf(1.0 - absf(elev) * 4.0, 0.0, 1.0) * smoothstep(-0.25, 0.0, elev)
	# Sun
	if sun_dir.y > -0.05:
		sun.visible = true
		sun.look_at_from_position(Vector3.ZERO, -sun_dir, Vector3.UP if absf(sun_dir.y) < 0.99 else Vector3.FORWARD)
		sun.light_energy = daylight * 1.6
		sun.light_color = Color(1.0, 0.93, 0.82).lerp(Color(1.0, 0.55, 0.3), dusk)
		sun.shadow_enabled = shadows and daylight > 0.05
	else:
		sun.visible = false
	var night := 1.0 - smoothstep(-0.2, 0.05, elev)
	moon.visible = night > 0.01
	if moon.visible:
		moon.look_at_from_position(Vector3.ZERO, sun_dir, Vector3.UP if absf(sun_dir.y) < 0.99 else Vector3.FORWARD)
		moon.light_energy = 0.22 * night
	# Colours
	var zen := Color(0.22, 0.45, 0.85).lerp(Color(0.02, 0.03, 0.08), night)
	var hor := Color(0.68, 0.8, 0.94).lerp(Color(0.05, 0.07, 0.14), night)
	hor = hor.lerp(Color(0.98, 0.56, 0.32), dusk * 0.75)
	zen = zen.lerp(Color(0.32, 0.3, 0.55), dusk * 0.4)
	env.ambient_light_color = Color(0.62, 0.7, 0.85).lerp(Color(0.17, 0.21, 0.36), night).lerp(Color(0.85, 0.6, 0.5), dusk * 0.4)
	env.ambient_light_energy = lerpf(0.95, 0.45, night)
	env.fog_light_color = hor
	env.fog_depth_begin = fog_far * 0.45
	env.fog_depth_end = fog_far
	env.fog_density = 1.0
	_sky_t -= delta
	if _sky_t <= 0.0:
		_sky_t = 0.5
		sky_mat.set_shader_parameter("zenith", zen)
		sky_mat.set_shader_parameter("horizon", hor)
		sky_mat.set_shader_parameter("ground", hor.darkened(0.3))
		sky_mat.set_shader_parameter("sun_dir", sun_dir)
		sky_mat.set_shader_parameter("sun_color", Color(1.0, 0.85, 0.6).lerp(Color(1.0, 0.5, 0.25), dusk))
		sky_mat.set_shader_parameter("night", night)
		sky_mat.set_shader_parameter("glow", dusk)
		RenderingServer.global_shader_parameter_set("sky_horizon", hor)
		RenderingServer.global_shader_parameter_set("sky_zenith", zen)
		RenderingServer.global_shader_parameter_set("sun_dir_g", sun_dir * clampf(daylight, 0.0, 1.0))
		sky_mat.set_shader_parameter("cloud_tint", Color(1, 1, 1).lerp(Color(0.1, 0.12, 0.17), night).lerp(Color(1.0, 0.72, 0.58), dusk * 0.6))
		cloud_mat.set_shader_parameter("tint", Color(1, 1, 1).lerp(Color(0.12, 0.14, 0.2), night).lerp(Color(1.0, 0.7, 0.55), dusk * 0.6))
	if follow:
		clouds.global_position = Vector3(follow.global_position.x, 160.0, follow.global_position.z)

func to_data() -> Dictionary:
	return {"time": time, "day": day}

func from_data(d: Dictionary) -> void:
	time = d.get("time", 0.3)
	day = d.get("day", 1)
