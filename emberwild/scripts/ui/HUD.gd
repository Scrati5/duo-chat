class_name HUD
extends Control
## In-game overlay: stat bars, hotbar, crosshair, multi-touch controls + keyboard/mouse fallback.

var player: Player
var day_night: DayNight
var mobs: MobManager
var active := false
var touch_mode := true
var sensitivity := 1.0
var show_fps := false
var biome_name := ""

signal open_inventory
signal open_pause

var _buttons := {}           # name -> [center, radius, label]
var _touch_owner := {}       # touch index -> "joy" / "look" / button name
var _joy_origin := Vector2.ZERO
var _joy_vec := Vector2.ZERO
var _look_start_t := 0.0
var _look_moved := 0.0
var _look_breaking := false
var _joy_start_t := 0.0
var _joy_moved := 0.0
var _jump_t := 0.0
var _drop_t := 0.0
var _tap_pending := 0.0       # a single right-side tap waits this long for a second tap before it counts as "use"
var _tap_pos := Vector2.ZERO
const DOUBLE_TAP := 0.28
var _hot_slot := -1
var _hot_t := 0.0
var _keys := {}
var _toasts: Array = []
var _hurt_flash := 0.0
var _font: Font

const JOY_R := 90.0

func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	_font = ThemeDB.fallback_font
	touch_mode = OS.has_feature("android") or OS.has_feature("ios") or DisplayServer.is_touchscreen_available()

func bind(p: Player, dn: DayNight, m: MobManager) -> void:
	player = p
	day_night = dn
	mobs = m
	p.toast.connect(toast)
	m.toast.connect(toast)
	p.hurt.connect(func(_a): _hurt_flash = 1.0)

func toast(t: String) -> void:
	_toasts.append([t, 3.5])
	if _toasts.size() > 4:
		_toasts.pop_front()

func _layout() -> void:
	var vs := size
	_buttons = {
		"mine": [Vector2(vs.x - 110, vs.y - 360), 66.0, "MINE"],
		"sprint": [Vector2(vs.x - 100, vs.y - 80), 44.0, "RUN"],
		"eat": [Vector2(vs.x - 215, vs.y - 90), 40.0, "EAT"],
		"drop": [Vector2(_hotbar_rect(Inventory.HOTBAR - 1).end.x + 42, vs.y - 47), 28.0, "DROP"],
		"menu": [Vector2(vs.x - 48, 46), 30.0, "II"],
		"bag": [Vector2(vs.x - 118, 46), 30.0, "BAG"],
		"cam": [Vector2(vs.x - 188, 46), 30.0, "CAM"],
	}

func _hotbar_rect(i: int) -> Rect2:
	var s := 66.0
	var gap := 6.0
	var total := Inventory.HOTBAR * s + (Inventory.HOTBAR - 1) * gap
	var x0 := (size.x - total) * 0.5
	return Rect2(Vector2(x0 + i * (s + gap), size.y - s - 14), Vector2(s, s))

func release_all() -> void:
	_touch_owner.clear()
	_joy_vec = Vector2.ZERO
	_keys.clear()
	if player:
		player.move_input = Vector2.ZERO
		player.jump_held = false
		player.break_held = false

# ---------------------------------------------------------------- input

func _input(event: InputEvent) -> void:
	if not active or player == null:
		return
	if event is InputEventScreenTouch:
		touch_mode = true
		_on_touch(event)
		get_viewport().set_input_as_handled()
	elif event is InputEventScreenDrag:
		_on_drag(event)
		get_viewport().set_input_as_handled()
	elif not touch_mode or not DisplayServer.is_touchscreen_available():
		_desktop_input(event)

func _on_touch(e: InputEventScreenTouch) -> void:
	var p := e.position
	if e.pressed:
		for bn in _buttons:
			var b: Array = _buttons[bn]
			if (bn == "eat" and not Items.is_consumable(player.inv.held_id())) or (bn == "drop" and player.inv.held_id() == 0):
				continue
			if p.distance_to(b[0]) <= b[1] + 10.0:
				_touch_owner[e.index] = bn
				_press(bn, true)
				return
		for i in Inventory.HOTBAR:
			if _hotbar_rect(i).grow(3).has_point(p):
				player.select_slot(i)
				_touch_owner[e.index] = "hotbar"
				_hot_slot = i
				_hot_t = Time.get_ticks_msec() / 1000.0
				return
		if p.x < size.x * 0.42 and not _touch_owner.values().has("joy"):
			_touch_owner[e.index] = "joy"
			_joy_origin = p
			_joy_vec = Vector2.ZERO
			_joy_start_t = Time.get_ticks_msec() / 1000.0
			_joy_moved = 0.0
		elif _tap_pending > 0.0 and p.distance_to(_tap_pos) < 140.0 and player.on_ground:
			# Second tap on the right side: jump (hold to keep jumping / swim up), and cancel the pending use.
			_tap_pending = 0.0
			_touch_owner[e.index] = "jumptap"
			player.jump_held = true
		elif not _touch_owner.values().has("look"):
			_touch_owner[e.index] = "look"
			_look_start_t = Time.get_ticks_msec() / 1000.0
			_look_moved = 0.0
			_look_breaking = false
	else:
		var own: String = _touch_owner.get(e.index, "")
		_touch_owner.erase(e.index)
		match own:
			"joy":
				_joy_vec = Vector2.ZERO

			"look":
				var dt := Time.get_ticks_msec() / 1000.0 - _look_start_t
				if _look_moved < 18.0 and dt < 0.25:
					if player.on_ground:
						_tap_pending = DOUBLE_TAP
						_tap_pos = p
					else:
						# Airborne: can't jump again anyway, so place/use right away (pillar jumping).
						player.use_action()
				_look_breaking = false
			"jumptap":
				player.jump_held = false
			"hotbar":
				_hot_slot = -1
			"":
				pass
			_:
				_press(own, false)

func _on_drag(e: InputEventScreenDrag) -> void:
	var own: String = _touch_owner.get(e.index, "")
	if own == "joy":
		_joy_moved += e.relative.length()
		var d := e.position - _joy_origin
		if d.length() > JOY_R:
			_joy_origin = e.position - d.normalized() * JOY_R
			d = d.normalized() * JOY_R
		_joy_vec = d / JOY_R
	elif own == "look" or own == "mine" or own == "jumptap":
		_look_moved += e.relative.length()
		player.look(e.relative * 0.0048 * sensitivity)

func _press(bn: String, down: bool) -> void:
	match bn:
		"jump": player.jump_held = down
		"mine": player.break_held = down
		"sprint":
			if down: player.sprint_on = not player.sprint_on
		"use":
			if down: player.use_action()
		"eat":
			if down: player.eat_held()
		"drop":
			if down:
				_drop_t = Time.get_ticks_msec() / 1000.0
			elif _drop_t > 0.0:
				# Tap drops one, hold drops the whole stack.
				player.drop_slot(player.inv.selected, Time.get_ticks_msec() / 1000.0 - _drop_t > 0.45)
				_drop_t = 0.0
		"bag":
			if down: open_inventory.emit()
		"menu":
			if down: open_pause.emit()
		"cam":
			if down: player.third_person = not player.third_person

func _desktop_input(event: InputEvent) -> void:
	if event is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		player.look(event.relative * 0.0025 * sensitivity)
	elif event is InputEventMouseButton:
		if Input.mouse_mode != Input.MOUSE_MODE_CAPTURED and event.pressed:
			Input.mouse_mode = Input.MOUSE_MODE_CAPTURED
			return
		match event.button_index:
			MOUSE_BUTTON_LEFT: player.break_held = event.pressed
			MOUSE_BUTTON_RIGHT:
				if event.pressed: player.use_action()
			MOUSE_BUTTON_WHEEL_UP:
				if event.pressed: player.select_slot((player.inv.selected + 7) % 8)
			MOUSE_BUTTON_WHEEL_DOWN:
				if event.pressed: player.select_slot((player.inv.selected + 1) % 8)
	elif event is InputEventKey and not event.echo:
		_keys[event.physical_keycode] = event.pressed
		if event.pressed:
			match event.physical_keycode:
				KEY_E, KEY_TAB: open_inventory.emit()
				KEY_ESCAPE: open_pause.emit()
				KEY_F5: player.third_person = not player.third_person
				KEY_Q: player.eat_held()
				KEY_F3: show_fps = not show_fps
				KEY_1, KEY_2, KEY_3, KEY_4, KEY_5, KEY_6, KEY_7, KEY_8:
					player.select_slot(event.physical_keycode - KEY_1)

func _k(code: int) -> bool:
	return _keys.get(code, false)

# ---------------------------------------------------------------- frame

func _process(delta: float) -> void:
	_layout()
	if active and player:
		var mv := _joy_vec
		mv.y = -mv.y
		if _k(KEY_W): mv.y += 1
		if _k(KEY_S): mv.y -= 1
		if _k(KEY_A): mv.x -= 1
		if _k(KEY_D): mv.x += 1
		player.move_input = mv.limit_length(1.0)
		if _tap_pending > 0.0:
			_tap_pending -= delta
			if _tap_pending <= 0.0:
				player.use_action()
		if _jump_t > 0.0:
			_jump_t -= delta
			player.jump_held = _jump_t > 0.0
		if not touch_mode or _keys.size() > 0:
			if _keys.has(KEY_SPACE): player.jump_held = _k(KEY_SPACE)
			if _keys.has(KEY_SHIFT): player.sprint_on = _k(KEY_SHIFT)
		# Long-press a hotbar slot = take that item off the hotbar
		if _hot_slot >= 0 and _touch_owner.values().has("hotbar") and Time.get_ticks_msec() / 1000.0 - _hot_t > 0.6:
			var it = player.inv.get_slot(_hot_slot)
			if it != null:
				var nm := Items.name_of(it.id)
				if player.inv.stow(_hot_slot):
					toast("%s moved to backpack" % nm)
				else:
					toast("Backpack full - %s discarded" % nm)
			_hot_slot = -1
	for t in _toasts:
		t[1] -= delta
	_toasts = _toasts.filter(func(t): return t[1] > 0)
	_hurt_flash = maxf(0.0, _hurt_flash - delta * 2.0)
	queue_redraw()

func _draw() -> void:
	if not active or player == null:
		return
	var vs := size
	# Overlays
	if player.head_in_water:
		draw_rect(Rect2(Vector2.ZERO, vs), Color(0.05, 0.25, 0.45, 0.35))
	if player.is_burning():
		draw_rect(Rect2(Vector2.ZERO, vs), Color(1.0, 0.4, 0.05, 0.18))
	if _hurt_flash > 0:
		draw_rect(Rect2(Vector2.ZERO, vs), Color(0.8, 0.0, 0.0, _hurt_flash * 0.3))
	if player.health <= 5:
		var pulse := 0.12 + 0.08 * sin(Time.get_ticks_msec() / 200.0)
		draw_rect(Rect2(Vector2.ZERO, vs), Color(0.6, 0.0, 0.0, pulse), false, 40.0)
	# Crosshair
	var c := vs * 0.5
	if not player.third_person or true:
		draw_line(c - Vector2(11, 0), c + Vector2(11, 0), Color(1, 1, 1, 0.85), 2.5)
		draw_line(c - Vector2(0, 11), c + Vector2(0, 11), Color(1, 1, 1, 0.85), 2.5)
	# Stat bars
	var y := 18.0
	_bar(Vector2(18, y), player.health / 20.0, Color(0.9, 0.22, 0.25), "Health", "%d" % ceil(player.health)); y += 30
	_bar(Vector2(18, y), player.food / 20.0, Color(0.95, 0.6, 0.2), "Food", "%d" % player.food); y += 30
	_bar(Vector2(18, y), player.water / 20.0, Color(0.25, 0.6, 0.98), "Water", "%d" % player.water); y += 30
	_bar(Vector2(18, y), player.stamina / 100.0, Color(0.95, 0.85, 0.25) if not player.sprinting else Color(1.0, 1.0, 0.5), "Stamina", "%d" % player.stamina); y += 30
	if player.air < 10.0:
		_bar(Vector2(18, y), player.air / 10.0, Color(0.7, 0.9, 1.0), "Air", ""); y += 30
	# Clock + biome
	var info := "%s   %s" % [day_night.clock_text(), biome_name]
	_text(Vector2(vs.x - 240 - _font.get_string_size(info, HORIZONTAL_ALIGNMENT_LEFT, -1, 18).x, 54), info, 18, UiKit.TEXT)
	if show_fps:
		_text(Vector2(18, y + 20), "FPS %d" % Engine.get_frames_per_second(), 18, Color(0.7, 1, 0.7))
	# Target info
	var tip := ""
	if player.target_mob:
		var m = player.target_mob
		var nm: String = MobManager.NAMES[m.type]
		if m.tamed:
			tip = "%s (%s)  - tap to %s" % [m.pet_name, nm, "follow" if m.sitting else "sit"]
		elif MobManager.TAME_FOOD.has(m.type):
			tip = "%s  - feed %s to tame" % [nm, Items.name_of(MobManager.TAME_FOOD[m.type])]
		else:
			tip = nm
	elif not player.target.is_empty():
		tip = Blocks.NAME[player.target.id]
	if tip != "":
		var w := _font.get_string_size(tip, HORIZONTAL_ALIGNMENT_LEFT, -1, 18).x
		draw_style_box(UiKit.sb(Color(0, 0, 0, 0.45), 10, 0, Color.TRANSPARENT, 0), Rect2(Vector2(c.x - w * 0.5 - 12, 12), Vector2(w + 24, 32)))
		_text(Vector2(c.x - w * 0.5, 35), tip, 18, UiKit.TEXT)
	# Hotbar
	for i in Inventory.HOTBAR:
		var r := _hotbar_rect(i)
		var sel := i == player.inv.selected
		draw_style_box(UiKit.sb(Color(0.08, 0.06, 0.06, 0.7), 12, 3 if sel else 2, UiKit.ACCENT if sel else Color(0.5, 0.38, 0.3, 0.6), 0), r.grow(4 if sel else 0))
		var s = player.inv.get_slot(i)
		if s != null:
			ItemIcon.draw_item(self, s.id, r.grow(-11), s.n, s.dur, Items.max_durability(s.id))
	var held = player.inv.held()
	if held != null:
		var hn := Items.name_of(held.id)
		var hw := _font.get_string_size(hn, HORIZONTAL_ALIGNMENT_LEFT, -1, 18).x
		_text(Vector2(c.x - hw * 0.5, _hotbar_rect(0).position.y - 12), hn, 18, UiKit.TEXT)
	# Toasts
	var ty := _hotbar_rect(0).position.y - 44
	for i in range(_toasts.size() - 1, -1, -1):
		var t: Array = _toasts[i]
		var a := clampf(t[1], 0.0, 1.0)
		var w := _font.get_string_size(t[0], HORIZONTAL_ALIGNMENT_LEFT, -1, 19).x
		draw_style_box(UiKit.sb(Color(0.1, 0.07, 0.06, 0.7 * a), 10, 0, Color.TRANSPARENT, 0), Rect2(Vector2(c.x - w * 0.5 - 14, ty - 24), Vector2(w + 28, 32)))
		_text(Vector2(c.x - w * 0.5, ty - 2), t[0], 19, Color(1, 0.95, 0.85, a))
		ty -= 38
	# Touch controls
	if touch_mode:
		if _touch_owner.values().has("joy"):
			draw_circle(_joy_origin, JOY_R, Color(1, 1, 1, 0.12))
			draw_arc(_joy_origin, JOY_R, 0, TAU, 48, Color(1, 1, 1, 0.35), 3.0, true)
			draw_circle(_joy_origin + _joy_vec * JOY_R, 38, Color(1, 1, 1, 0.45))
		else:
			var hint := Vector2(170, vs.y - 170)
			draw_arc(hint, JOY_R, 0, TAU, 48, Color(1, 1, 1, 0.15), 3.0, true)
			draw_circle(hint, 30, Color(1, 1, 1, 0.12))
		for bn in _buttons:
			var b: Array = _buttons[bn]
			if (bn == "eat" and not Items.is_consumable(player.inv.held_id())) or (bn == "drop" and player.inv.held_id() == 0):
				continue
			var on: bool = _touch_owner.values().has(bn) or (bn == "sprint" and player.sprint_on) or (bn == "cam" and player.third_person)
			var col := Color(0.95, 0.52, 0.2, 0.55) if on else Color(0.1, 0.08, 0.08, 0.42)
			draw_circle(b[0], b[1], col)
			draw_arc(b[0], b[1], 0, TAU, 40, Color(1, 0.9, 0.8, 0.5), 2.5, true)
			var fs := 18 if b[1] > 35 else 15
			var lw := _font.get_string_size(b[2], HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x
			_text(b[0] + Vector2(-lw * 0.5, fs * 0.35), b[2], fs, Color(1, 0.97, 0.9, 0.95))

func _bar(p: Vector2, f: float, col: Color, label: String, val: String) -> void:
	var w := 210.0
	var h := 20.0
	draw_style_box(UiKit.sb(Color(0, 0, 0, 0.5), 8, 0, Color.TRANSPARENT, 0), Rect2(p, Vector2(w, h)))
	if f > 0.0:
		draw_style_box(UiKit.sb(col, 8, 0, Color.TRANSPARENT, 0), Rect2(p, Vector2(maxf(w * clampf(f, 0, 1), 12), h)))
	_text(p + Vector2(8, 15), label, 14, Color(1, 1, 1, 0.95))
	_text(p + Vector2(w + 8, 16), val, 16, UiKit.TEXT)

func _text(p: Vector2, t: String, fs: int, col: Color) -> void:
	draw_string_outline(_font, p, t, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, 4, Color(0, 0, 0, 0.7 * col.a))
	draw_string(_font, p, t, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, col)
