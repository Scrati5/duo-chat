class_name CustomizeUI
extends Control
## Character creator / wardrobe: body shape, face, hair and every clothing piece (style, 2 colours, pattern).

var look: Dictionary
var preview: CharacterModel
var _pivot: Node3D
var _vp: SubViewport
var _dragging := false
var _rot := 0.4
var _content: VBoxContainer
var _tab := "body"
signal done(look: Dictionary)

func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	theme = UiKit.theme()
	var bg := ColorRect.new()
	bg.color = Color(0.07, 0.06, 0.08, 0.96)
	bg.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	add_child(bg)
	var root := HBoxContainer.new()
	root.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	root.add_theme_constant_override("separation", 0)
	add_child(root)
	# Preview
	var pv := SubViewportContainer.new()
	pv.stretch = true
	pv.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	pv.size_flags_stretch_ratio = 0.8
	pv.gui_input.connect(_preview_input)
	root.add_child(pv)
	_vp = SubViewport.new()
	_vp.own_world_3d = true
	_vp.transparent_bg = false
	_vp.msaa_3d = Viewport.MSAA_4X
	pv.add_child(_vp)
	var env := WorldEnvironment.new()
	var e := Environment.new()
	e.background_mode = Environment.BG_COLOR
	e.background_color = Color(0.16, 0.13, 0.14)
	e.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	e.ambient_light_color = Color(0.7, 0.68, 0.75)
	e.ambient_light_energy = 0.45
	e.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	env.environment = e
	_vp.add_child(env)
	var key := DirectionalLight3D.new()
	key.rotation = Vector3(-0.6, 0.5, 0)
	key.light_energy = 1.0
	key.shadow_enabled = true
	_vp.add_child(key)
	var rim := OmniLight3D.new()
	rim.position = Vector3(-1.5, 2.2, 1.5)
	rim.light_color = Color(1.0, 0.6, 0.35)
	rim.light_energy = 0.9
	rim.omni_range = 5.0
	_vp.add_child(rim)
	var floor_mi := MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 0.8
	cyl.bottom_radius = 0.85
	cyl.height = 0.1
	floor_mi.mesh = cyl
	var fm := StandardMaterial3D.new()
	fm.albedo_color = Color(0.35, 0.27, 0.22)
	floor_mi.material_override = fm
	floor_mi.position = Vector3(0, -0.05, 0)
	_vp.add_child(floor_mi)
	var cam := Camera3D.new()
	cam.position = Vector3(0, 1.0, 4.4)
	cam.rotation = Vector3(-0.08, 0, 0)
	cam.fov = 36
	_vp.add_child(cam)
	_pivot = Node3D.new()
	_vp.add_child(_pivot)
	preview = CharacterModel.new()
	_pivot.add_child(preview)
	# Editor panel
	var panel := PanelContainer.new()
	panel.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	panel.size_flags_stretch_ratio = 1.2
	root.add_child(panel)
	var v := VBoxContainer.new()
	panel.add_child(v)
	var top := HBoxContainer.new()
	v.add_child(top)
	top.add_child(UiKit.label("Wardrobe", 28, UiKit.ACCENT))
	var sp := Control.new()
	sp.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	top.add_child(sp)
	top.add_child(UiKit.button("Randomise", _randomize, 0, 18))
	top.add_child(UiKit.button("Done", _done, 110))
	var tabs := HBoxContainer.new()
	v.add_child(tabs)
	for t in [["body", "Body"], ["hair", "Hair & Face"], ["hat", "Hat"], ["top", "Top"], ["bottom", "Bottoms"], ["shoes", "Shoes"], ["extra", "Extra"]]:
		var b := UiKit.button(t[1], _set_tab.bind(t[0]), 0, 16)
		b.custom_minimum_size.y = 46
		tabs.add_child(b)
	var scroll := ScrollContainer.new()
	scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	v.add_child(scroll)
	_content = VBoxContainer.new()
	_content.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_content.add_theme_constant_override("separation", 12)
	scroll.add_child(_content)

func open(l: Dictionary) -> void:
	look = l.duplicate(true)
	visible = true
	_apply()
	_build()

func _process(delta: float) -> void:
	if visible and _pivot:
		if not _dragging:
			_rot += delta * 0.3
		_pivot.rotation.y = _rot
		preview.animate(delta, 0.0, false)

func _preview_input(e: InputEvent) -> void:
	if e is InputEventMouseButton:
		_dragging = e.pressed
	elif e is InputEventMouseMotion and _dragging:
		_rot += e.relative.x * 0.01

func _apply() -> void:
	preview.apply(look)

func _set_tab(t: String) -> void:
	_tab = t
	_build()

func _build() -> void:
	for c in _content.get_children():
		c.queue_free()
	match _tab:
		"body":
			_section("Skin tone")
			_swatches(Appearance.SKIN_TONES, "skin", "")
			_slider("Height", 0.85, 1.15, "height")
			_slider("Build", 0.8, 1.3, "build")
			_slider("Head size", 0.88, 1.15, "head")
			_section("Eye colour")
			_swatches(["#3d6b4a", "#5a3a22", "#2c4f8a", "#7a7f88", "#a07a2a", "#6a2f7a", "#1a1a1a", "#b03030"], "eye_color", "")
		"hair":
			_cycler("Hair style", Appearance.HAIR_STYLES, "hair", "")
			_section("Hair colour")
			_swatches(Appearance.HAIR_COLORS, "hair_color", "")
			_cycler("Face detail", Appearance.FACIAL, "facial", "")
		_:
			_cycler("Style", Appearance.styles_for(_tab), _tab, "style")
			_section("Main colour")
			_swatches(Appearance.SWATCHES, _tab, "a")
			_section("Accent colour")
			_swatches(Appearance.SWATCHES, _tab, "b")
			_cycler("Pattern", Appearance.PATTERNS, _tab, "pattern")

func _getv(key: String, sub: String):
	return look[key][sub] if sub != "" else look[key]

func _setv(key: String, sub: String, v) -> void:
	if sub != "":
		look[key][sub] = v
	else:
		look[key] = v
	_apply()

func _section(t: String) -> void:
	_content.add_child(UiKit.label(t, 19, UiKit.MUTED))

func _swatches(list: Array, key: String, sub: String) -> void:
	var current: Color = _getv(key, sub)
	var flow := HFlowContainer.new()
	flow.add_theme_constant_override("h_separation", 8)
	flow.add_theme_constant_override("v_separation", 8)
	_content.add_child(flow)
	for hx in list:
		var col := Color.html(hx)
		var b := Button.new()
		b.custom_minimum_size = Vector2(48, 48)
		b.focus_mode = Control.FOCUS_NONE
		var sel := col.is_equal_approx(current)
		for st in ["normal", "hover", "pressed"]:
			b.add_theme_stylebox_override(st, UiKit.sb(col, 24, 4 if sel else 2, Color.WHITE if sel else Color(0, 0, 0, 0.5), 0))
		b.pressed.connect(_swatch_pressed.bind(key, sub, col))
		flow.add_child(b)
	var picker := ColorPickerButton.new()
	picker.custom_minimum_size = Vector2(110, 48)
	picker.text = "Custom"
	picker.color = current
	picker.edit_alpha = false
	picker.focus_mode = Control.FOCUS_NONE
	picker.color_changed.connect(_picker_changed.bind(key, sub))
	flow.add_child(picker)

func _swatch_pressed(key: String, sub: String, col: Color) -> void:
	_setv(key, sub, col)
	_build()

func _picker_changed(col: Color, key: String, sub: String) -> void:
	_setv(key, sub, col)

func _slider(t: String, lo: float, hi: float, key: String) -> void:
	var h := HBoxContainer.new()
	_content.add_child(h)
	var l := UiKit.label(t, 19, UiKit.MUTED)
	l.custom_minimum_size.x = 130
	h.add_child(l)
	var s := HSlider.new()
	s.min_value = lo
	s.max_value = hi
	s.step = 0.01
	s.value = look[key]
	s.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	s.custom_minimum_size.y = 44
	s.value_changed.connect(_slider_changed.bind(key))
	h.add_child(s)

func _slider_changed(v: float, key: String) -> void:
	_setv(key, "", v)

func _cycler(t: String, opts: Array, key: String, sub: String) -> void:
	var h := HBoxContainer.new()
	_content.add_child(h)
	var l := UiKit.label(t, 19, UiKit.MUTED)
	l.custom_minimum_size.x = 130
	h.add_child(l)
	var cur: int = int(_getv(key, sub))
	var val := UiKit.label(opts[cur], 21, UiKit.TEXT)
	val.custom_minimum_size.x = 170
	val.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	h.add_child(UiKit.button("<", _cycle.bind(key, sub, opts, val, -1), 60))
	h.add_child(val)
	h.add_child(UiKit.button(">", _cycle.bind(key, sub, opts, val, 1), 60))

func _cycle(key: String, sub: String, opts: Array, val: Label, d: int) -> void:
	var i: int = (int(_getv(key, sub)) + d + opts.size()) % opts.size()
	val.text = opts[i]
	_setv(key, sub, i)

func _randomize() -> void:
	look = Appearance.randomize_look()
	_apply()
	_build()

func _done() -> void:
	visible = false
	done.emit(look)
