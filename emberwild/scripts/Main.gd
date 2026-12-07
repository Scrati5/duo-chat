extends Node3D
## Game bootstrap: builds the scene, runs the state machine, menus, saving.

const SAVE_PATH := "user://emberwild_save.dat"
const SETTINGS_PATH := "user://settings.cfg"

enum { S_TITLE, S_LOADING, S_PLAY, S_MENU, S_DEAD }

var state := S_TITLE
var world: VoxelWorld
var fire: FireSystem
var mobs: MobManager
var player: Player
var day_night: DayNight
var gen: WorldGen
var look: Dictionary
var hud: HUD
var inv_ui: InventoryUI
var cust_ui: CustomizeUI
var ui: CanvasLayer
var title_box: Control
var pause_box: Control
var settings_box: Control
var death_box: Control
var loading_label: Label
var death_label: Label

var settings := {"gfx": 1, "render": 7, "scale": 0.75, "sun_shadows": false, "sens": 1.0, "fps": false, "auto_jump": false}
var has_save := false
var _autosave_t := 0.0
var _biome_t := 0.0
var _orbit := 0.0
var _customize_then_play := false
var _tips_shown := false
var physics: WorldPhysics
var vignette: ColorRect

func _ready() -> void:
	Items.init()
	Mesher.init()
	_load_settings()
	Engine.max_fps = 0
	var we := WorldEnvironment.new()
	add_child(we)
	day_night = DayNight.new()
	add_child(day_night)
	day_night.setup(we)
	world = VoxelWorld.new()
	add_child(world)
	fire = FireSystem.new()
	add_child(fire)
	fire.setup(world)
	mobs = MobManager.new()
	add_child(mobs)
	player = Player.new()
	add_child(player)
	player.world = world
	player.mobs = mobs
	player.fire = fire
	mobs.setup(world, player, day_night)
	physics = WorldPhysics.new()
	add_child(physics)
	physics.setup(world, player)
	player.physics = physics
	day_night.follow = player
	world.block_changed.connect(_on_block_changed)
	player.died.connect(_on_died)
	player.open_crafting.connect(func(_s): _open_inventory())
	_build_ui()
	_apply_settings()
	has_save = FileAccess.file_exists(SAVE_PATH)
	if has_save and _load_game():
		pass
	else:
		has_save = false
		_new_world(randi())
	player.set_look(look)
	_show_title()
	var args := OS.get_cmdline_user_args()
	if "autoplay" in args:
		_hide_all()
		_start_loading()
	if "wardrobe" in args:
		_open_wardrobe()
	for a in args:
		if a.begins_with("time="):
			day_night.time = float(a.substr(5))
		if a.begins_with("gfx="):
			settings.gfx = int(a.substr(4))
			_apply_settings()
		if a.begins_with("seed="):
			_new_world(int(a.substr(5)))
		if a == "tp":
			player.third_person = true
		if a.begins_with("at="):
			var xz := a.substr(3).split(",")
			var ax := int(xz[0]); var az := int(xz[1])
			player.pos = Vector3(ax + 0.5, gen.column(ax, az).x + 1.5, az + 0.5)
		if a.begins_with("shot="):
			_shot_path = a.substr(5)
		if a.begins_with("yaw="):
			_shot_yaw = float(a.substr(4))

var _shot_path := ""
var _shot_yaw := INF
var _shot_t := 0.0
func _debug_shot(delta: float) -> void:
	if _shot_path == "":
		return
	if state == S_PLAY or cust_ui.visible or state == S_TITLE or state == S_MENU:
		_shot_t += delta
		if _shot_t > 3.0 and _shot_t - delta <= 3.0 and "inv" in OS.get_cmdline_user_args():
			for id in [Blocks.LOG_ASH, Blocks.PLANKS, Items.STICK, Blocks.RUBBLE, Items.EMBER_COAL, Items.TOOL_BASE, Items.DUSKBERRY, Blocks.TORCH, Items.CUP_WATER]:
				player.inv.add(id, 6)
			_open_inventory()
		if _shot_yaw != INF:
			player.yaw = _shot_yaw
		if "mine" in OS.get_cmdline_user_args() and state == S_PLAY:
			player.pitch = -0.75
			player.break_held = true
			if _shot_t > 3.75 and player._stroke < 0.36:
				return
		if _shot_t > 4.0:
			print("FPS ", Engine.get_frames_per_second(), " chunks ", world.loaded_count(), " pos ", player.pos)
			get_viewport().get_texture().get_image().save_png(_shot_path)
			get_tree().quit()

# ---------------------------------------------------------------- world lifecycle

func _new_world(s: int) -> void:
	world.reset_world(s)
	if physics: physics.reset()
	gen = WorldGen.new(s)
	player.gen = gen
	for m in mobs.mobs.duplicate():
		mobs._free(m)
	fire.fires.clear()
	player.inv = Inventory.new()
	player.inv.changed.connect(player._on_inv_changed)
	player.health = 20; player.food = 20; player.water = 20; player.stamina = 100
	day_night.time = 0.3
	day_night.day = 1
	var sp := _find_spawn()
	player.pos = Vector3(sp.x + 0.5, gen.column(sp.x, sp.y).x + 1.5, sp.y + 0.5)
	player.spawn_point = player.pos
	player.fall_peak = player.pos.y
	player.yaw = 0.0
	player.pitch = -0.1
	_tips_shown = false

func _find_spawn() -> Vector2i:
	for r in range(0, 4000, 24):
		for i in 12:
			var a := TAU * i / 12.0
			var x := int(cos(a) * r)
			var z := int(sin(a) * r)
			var c := gen.column(x, z)
			if c.y in [WorldGen.MEADOW, WorldGen.FOREST] and c.x > WorldGen.SEA + 1:
				return Vector2i(x, z)
	return Vector2i.ZERO

func _process(delta: float) -> void:
	_debug_shot(delta)
	world.update_focus(player.pos)
	match state:
		S_TITLE:
			_orbit += delta * 0.05
			player.yaw = _orbit
			player.pitch = -0.22
			player._update_visuals(delta)
			player.position = player.pos + Vector3(0, 14, 0)
			player.viewmodel.visible = false
			player.highlight.visible = false
		S_LOADING:
			player._update_visuals(delta)
			var n := world.loaded_count()
			loading_label.text = "Shaping the land... %d" % n
			if world.is_area_ready(player.pos, 2):
				_settle_player()
				loading_label.visible = false
				_set_state(S_PLAY)
				if not _tips_shown:
					_tips_shown = true
					hud.toast("Hold MINE (or long-press) to gather. Tap to use/place.")
					hud.toast("Open BAG to craft: logs -> planks -> workbench.")
		S_PLAY:
			if world.is_loaded(floori(player.pos.x), floori(player.pos.z)):
				player.tick(delta)
			_autosave_t += delta
			if _autosave_t > 60.0:
				_autosave_t = 0.0
				save_game()
			_biome_t -= delta
			if _biome_t <= 0:
				_biome_t = 0.5
				hud.biome_name = WorldGen.BIOME_NAMES[gen.column(floori(player.pos.x), floori(player.pos.z)).y]
		S_MENU, S_DEAD:
			player._update_visuals(delta)

## Put the player on solid ground with headroom (not inside or on top of a tree).
func _settle_player() -> void:
	var bx := floori(player.pos.x)
	var bz := floori(player.pos.z)
	if not VoxelPhysics._overlaps(world, player.pos, Player.HALF, Player.HEIGHT) and \
			VoxelPhysics._overlaps(world, player.pos - Vector3(0, 0.3, 0), Player.HALF, Player.HEIGHT):
		return
	for r in range(0, 8):
		for dx in range(-r, r + 1):
			for dz in range(-r, r + 1):
				if maxi(absi(dx), absi(dz)) != r:
					continue
				var x := bx + dx
				var z := bz + dz
				var y := WorldGen.H - 2
				while y > 1:
					var b := world.get_block(x, y, z)
					if Blocks.SOLID[b] == 1 and b not in [Blocks.LEAVES_ASH, Blocks.LEAVES_FIR, Blocks.LEAVES_PALE, Blocks.LOG_ASH, Blocks.LOG_FIR, Blocks.LOG_PALE]:
						break
					y -= 1
				if not world.is_solid(x, y + 1, z) and not world.is_solid(x, y + 2, z) and world.get_block(x, y + 1, z) != Blocks.WATER:
					player.pos = Vector3(x + 0.5, y + 1.02, z + 0.5)
					player.fall_peak = player.pos.y
					player.vel = Vector3.ZERO
					return

func _set_state(s: int) -> void:
	state = s
	hud.active = s == S_PLAY
	if s != S_PLAY:
		hud.release_all()
		if Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
			Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
	mobs.process_mode = Node.PROCESS_MODE_INHERIT if s == S_PLAY else Node.PROCESS_MODE_DISABLED
	fire.process_mode = Node.PROCESS_MODE_INHERIT if s == S_PLAY or s == S_MENU else Node.PROCESS_MODE_DISABLED
	day_night.process_mode = Node.PROCESS_MODE_INHERIT if s != S_TITLE else Node.PROCESS_MODE_DISABLED

func _on_block_changed(_p: Vector3i, old_id: int, new_id: int) -> void:
	if old_id == Blocks.CAMPFIRE or new_id == Blocks.CAMPFIRE:
		fire.refresh()

func _on_died(reason: String) -> void:
	death_label.text = "You %s." % reason
	_hide_all()
	death_box.visible = true
	_set_state(S_DEAD)

func _notification(what: int) -> void:
	match what:
		NOTIFICATION_APPLICATION_PAUSED, NOTIFICATION_WM_CLOSE_REQUEST, NOTIFICATION_APPLICATION_FOCUS_OUT:
			if state == S_PLAY or state == S_MENU:
				save_game()
			if what == NOTIFICATION_WM_CLOSE_REQUEST:
				get_tree().quit()
		NOTIFICATION_WM_GO_BACK_REQUEST:
			if state == S_PLAY:
				_open_pause()
			elif state == S_MENU:
				_resume()

# ---------------------------------------------------------------- UI

func _build_ui() -> void:
	# Lens vignette under the HUD (High/Ultra).
	var vl := CanvasLayer.new()
	vl.layer = 0
	add_child(vl)
	vignette = ColorRect.new()
	vignette.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	vignette.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var vs := Shader.new()
	vs.code = "shader_type canvas_item;\nvoid fragment() { vec2 d = (UV - 0.5) * vec2(1.25, 1.0); float v = smoothstep(0.38, 0.95, length(d)); COLOR = vec4(0.02, 0.015, 0.01, v * 0.38); }"
	var vm := ShaderMaterial.new()
	vm.shader = vs
	vignette.material = vm
	vl.add_child(vignette)
	ui = CanvasLayer.new()
	add_child(ui)
	var root := Control.new()
	root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.theme = UiKit.theme()
	ui.add_child(root)
	hud = HUD.new()
	root.add_child(hud)
	hud.bind(player, day_night, mobs)
	hud.open_inventory.connect(_open_inventory)
	hud.open_pause.connect(_open_pause)
	loading_label = UiKit.label("Shaping the land...", 30, UiKit.TEXT)
	loading_label.set_anchors_preset(Control.PRESET_CENTER)
	loading_label.position = Vector2(-160, -20)
	loading_label.visible = false
	root.add_child(loading_label)
	inv_ui = InventoryUI.new()
	inv_ui.visible = false
	root.add_child(inv_ui)
	inv_ui.closed.connect(_resume)
	cust_ui = CustomizeUI.new()
	cust_ui.visible = false
	root.add_child(cust_ui)
	cust_ui.done.connect(_on_customized)
	# Title
	title_box = Control.new()
	title_box.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	root.add_child(title_box)
	var shade := ColorRect.new()
	shade.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	shade.color = Color(0, 0, 0, 0.25)
	shade.mouse_filter = Control.MOUSE_FILTER_IGNORE
	title_box.add_child(shade)
	var tv := VBoxContainer.new()
	tv.set_anchors_preset(Control.PRESET_CENTER_LEFT)
	tv.position = Vector2(80, -230)
	tv.add_theme_constant_override("separation", 14)
	title_box.add_child(tv)
	var t := UiKit.label("EMBERWILD", 84, Color(1.0, 0.72, 0.38))
	t.add_theme_constant_override("outline_size", 14)
	t.add_theme_color_override("font_outline_color", Color(0.25, 0.08, 0.02))
	tv.add_child(t)
	tv.add_child(UiKit.label("Survive. Build. Kindle the wild.", 24, UiKit.TEXT))
	var gap := Control.new()
	gap.custom_minimum_size.y = 20
	tv.add_child(gap)
	var cont := UiKit.button("Continue", _continue, 320, 26)
	cont.name = "Continue"
	tv.add_child(cont)
	tv.add_child(UiKit.button("New World", _new_game, 320, 26))
	tv.add_child(UiKit.button("Wardrobe", _open_wardrobe, 320, 26))
	tv.add_child(UiKit.button("Settings", _open_settings, 320, 26))
	# Pause
	pause_box = _menu_panel("Paused", [["Resume", _resume], ["Wardrobe", _open_wardrobe], ["Settings", _open_settings], ["Save & Exit to Title", _save_and_title]])
	root.add_child(pause_box)
	# Death
	death_box = _menu_panel("You have fallen", [["Rise again", _respawn]])
	death_label = UiKit.label("", 22, UiKit.TEXT)
	death_box.get_node("Panel/VBox").add_child(death_label)
	death_box.get_node("Panel/VBox").move_child(death_label, 1)
	root.add_child(death_box)
	settings_box = _build_settings()
	root.add_child(settings_box)
	_hide_all()

func _menu_panel(title: String, items: Array) -> Control:
	var c := Control.new()
	c.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.5)
	dim.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	c.add_child(dim)
	var p := PanelContainer.new()
	p.name = "Panel"
	p.set_anchors_preset(Control.PRESET_CENTER)
	p.grow_horizontal = Control.GROW_DIRECTION_BOTH
	p.grow_vertical = Control.GROW_DIRECTION_BOTH
	c.add_child(p)
	var v := VBoxContainer.new()
	v.name = "VBox"
	v.add_theme_constant_override("separation", 12)
	p.add_child(v)
	v.add_child(UiKit.label(title, 34, UiKit.ACCENT))
	for it in items:
		v.add_child(UiKit.button(it[0], it[1], 360, 24))
	return c

func _build_settings() -> Control:
	var c := _menu_panel("Settings", [])
	var v: VBoxContainer = c.get_node("Panel/VBox")
	_setting_choice(v, "Graphics", ["Balanced", "High", "Ultra"], "gfx")
	_setting_slider(v, "View distance", 4, 14, 1, "render")
	_setting_slider(v, "Look sensitivity", 0.3, 2.5, 0.05, "sens")
	_setting_slider(v, "Render scale", 0.5, 1.0, 0.05, "scale")
	_setting_toggle(v, "Sun shadows", "sun_shadows")
	_setting_toggle(v, "Auto-jump", "auto_jump")
	_setting_toggle(v, "Show FPS", "fps")
	v.add_child(UiKit.button("Back", _close_settings, 360, 24))
	return c

func _on_setting(val, key: String) -> void:
	if key == "render":
		val = int(val)
	settings[key] = val
	_apply_settings()

func _setting_slider(v: VBoxContainer, label: String, lo: float, hi: float, st: float, key: String) -> void:
	var h := HBoxContainer.new()
	v.add_child(h)
	var l := UiKit.label(label, 20, UiKit.TEXT)
	l.custom_minimum_size.x = 200
	h.add_child(l)
	var s := HSlider.new()
	s.min_value = lo
	s.max_value = hi
	s.step = st
	s.value = settings[key]
	s.custom_minimum_size = Vector2(260, 44)
	h.add_child(s)
	var vl := UiKit.label(str(settings[key]), 20, UiKit.MUTED)
	vl.custom_minimum_size.x = 50
	h.add_child(vl)
	s.value_changed.connect(func(x): vl.text = str(snappedf(x, 0.01)))
	s.value_changed.connect(_on_setting.bind(key))

func _setting_choice(v: VBoxContainer, label: String, opts: Array, key: String) -> void:
	var b := Button.new()
	b.focus_mode = Control.FOCUS_NONE
	b.add_theme_font_size_override("font_size", 20)
	b.custom_minimum_size = Vector2(360, 48)
	b.text = "%s: %s" % [label, opts[int(settings[key])]]
	b.pressed.connect(func():
		var i := (int(settings[key]) + 1) % opts.size()
		b.text = "%s: %s" % [label, opts[i]]
		_on_setting(i, key))
	v.add_child(b)

func _setting_toggle(v: VBoxContainer, label: String, key: String) -> void:
	var cb_box := CheckButton.new()
	cb_box.text = label
	cb_box.button_pressed = settings[key]
	cb_box.add_theme_font_size_override("font_size", 20)
	cb_box.focus_mode = Control.FOCUS_NONE
	cb_box.toggled.connect(_on_setting.bind(key))
	v.add_child(cb_box)

func _hide_all() -> void:
	for b in [title_box, pause_box, settings_box, death_box]:
		b.visible = false
	inv_ui.visible = false
	cust_ui.visible = false

func _show_title() -> void:
	_hide_all()
	title_box.visible = true
	title_box.find_child("Continue", true, false).visible = has_save
	_set_state(S_TITLE)

func _continue() -> void:
	_hide_all()
	_start_loading()

func _new_game() -> void:
	_new_world(randi())
	has_save = false
	_customize_then_play = true
	_hide_all()
	cust_ui.open(look)

func _start_loading() -> void:
	loading_label.visible = true
	player.pitch = 0.0
	_set_state(S_LOADING)

func _open_wardrobe() -> void:
	_customize_then_play = false
	_hide_all()
	cust_ui.open(look)

func _on_customized(l: Dictionary) -> void:
	look = l
	player.set_look(look)
	_save_settings()
	if _customize_then_play:
		_customize_then_play = false
		_start_loading()
	elif state == S_TITLE:
		_show_title()
	else:
		_resume()

func _open_inventory() -> void:
	if state != S_PLAY:
		return
	_set_state(S_MENU)
	inv_ui.open(player)

func _open_pause() -> void:
	if state != S_PLAY:
		return
	_set_state(S_MENU)
	_hide_all()
	pause_box.visible = true

func _resume() -> void:
	_hide_all()
	_set_state(S_PLAY)

var _settings_from := S_TITLE
func _open_settings() -> void:
	_settings_from = state
	_hide_all()
	settings_box.visible = true

func _close_settings() -> void:
	_save_settings()
	settings_box.visible = false
	if _settings_from == S_TITLE:
		_show_title()
	else:
		pause_box.visible = true

func _save_and_title() -> void:
	save_game()
	has_save = true
	_show_title()

func _respawn() -> void:
	player.respawn()
	_hide_all()
	_start_loading()

func _apply_settings() -> void:
	world.render_dist = int(settings.render)
	get_viewport().scaling_3d_mode = Viewport.SCALING_3D_MODE_FSR
	get_viewport().scaling_3d_scale = float(settings.scale)
	day_night.set_view(int(settings.render))
	var q := int(settings.get("gfx", 1))
	day_night.set_quality(q)
	day_night.set_shadows(settings.sun_shadows or q == 2)
	get_viewport().msaa_3d = Viewport.MSAA_4X if q == 2 else Viewport.MSAA_2X
	RenderingServer.global_shader_parameter_set("gfx_quality", float(q))
	if vignette: vignette.visible = q >= 1
	hud.sensitivity = settings.sens
	hud.show_fps = settings.fps
	player.auto_jump = settings.auto_jump
	player.camera.far = settings.render * 16.0 + 80.0

# ---------------------------------------------------------------- persistence

func save_game() -> void:
	var d := {
		"version": 1,
		"seed": world.seed_val,
		"player": player.to_data(),
		"mods": world.mods,
		"time": day_night.to_data(),
		"pets": mobs.to_data(),
	}
	var f := FileAccess.open(SAVE_PATH, FileAccess.WRITE)
	if f:
		f.store_var(d)
		f.close()
		has_save = true
	_save_settings()

func _load_game() -> bool:
	var f := FileAccess.open(SAVE_PATH, FileAccess.READ)
	if f == null:
		return false
	var d = f.get_var()
	f.close()
	if typeof(d) != TYPE_DICTIONARY or not d.has("seed"):
		return false
	world.reset_world(int(d.seed))
	gen = WorldGen.new(int(d.seed))
	player.gen = gen
	world.mods = d.mods
	for key in world.mods:
		var m: Dictionary = world.mods[key]
		for idx in m:
			var id: int = m[idx]
			if Blocks.LIGHT[id] > 0.0:
				var lx: int = idx / (16 * 128)
				var lz: int = (idx / 128) % 16
				var y: int = idx % 128
				world.lights[Vector3i(key.x * 16 + lx, y, key.y * 16 + lz)] = id
	player.from_data(d.player)
	day_night.from_data(d.time)
	mobs.from_data(d.get("pets", []))
	fire.register_existing()
	_tips_shown = true
	return true

func _load_settings() -> void:
	var cf := ConfigFile.new()
	if cf.load(SETTINGS_PATH) == OK:
		for k in settings:
			settings[k] = cf.get_value("settings", k, settings[k])
		var l = cf.get_value("player", "look", null)
		if l != null:
			look = Appearance.from_save(l)
			return
	look = Appearance.default_look()

func _save_settings() -> void:
	var cf := ConfigFile.new()
	for k in settings:
		cf.set_value("settings", k, settings[k])
	cf.set_value("player", "look", Appearance.to_save(look))
	cf.save(SETTINGS_PATH)
