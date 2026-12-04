class_name InventoryUI
extends Control
## Backpack grid + crafting list.

var player: Player
var _slots: Array[ItemIcon] = []
var _picked := -1
var _craft_box: VBoxContainer
var _info: Label
var _stations := {}
signal closed

func _ready() -> void:
	set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	theme = UiKit.theme()
	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.55)
	dim.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	add_child(dim)
	var margin := MarginContainer.new()
	margin.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	for side in ["left", "right", "top", "bottom"]:
		margin.add_theme_constant_override("margin_" + side, 28)
	add_child(margin)
	var panel := PanelContainer.new()
	margin.add_child(panel)
	var root := HBoxContainer.new()
	root.add_theme_constant_override("separation", 22)
	panel.add_child(root)
	# Left: backpack
	var left := VBoxContainer.new()
	root.add_child(left)
	var head := HBoxContainer.new()
	left.add_child(head)
	head.add_child(UiKit.label("Backpack", 26, UiKit.ACCENT))
	var sp := Control.new()
	sp.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	head.add_child(sp)
	head.add_child(UiKit.button("Stow", _stow, 0, 18))
	head.add_child(UiKit.button("Drop 1", _drop_one, 0, 18))
	head.add_child(UiKit.button("Drop all", _discard, 0, 18))
	left.add_child(UiKit.label("Tap two slots to swap. Top row is your hotbar. Pick a slot, then Stow (to backpack) or Drop it on the ground.", 15, UiKit.MUTED))
	var grid := GridContainer.new()
	grid.columns = 8
	grid.add_theme_constant_override("h_separation", 6)
	grid.add_theme_constant_override("v_separation", 8)
	left.add_child(grid)
	for i in Inventory.SIZE:
		var ic := ItemIcon.new()
		ic.custom_minimum_size = Vector2(64, 64)
		ic.gui_input.connect(_slot_input.bind(i))
		grid.add_child(ic)
		_slots.append(ic)
		if i == Inventory.HOTBAR - 1:
			pass
	_info = UiKit.label("", 17, UiKit.TEXT)
	_info.autowrap_mode = TextServer.AUTOWRAP_WORD
	_info.custom_minimum_size = Vector2(540, 60)
	left.add_child(_info)
	# Right: crafting
	var right := VBoxContainer.new()
	right.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	root.add_child(right)
	var rh := HBoxContainer.new()
	right.add_child(rh)
	rh.add_child(UiKit.label("Crafting", 26, UiKit.ACCENT))
	var sp2 := Control.new()
	sp2.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	rh.add_child(sp2)
	rh.add_child(UiKit.button("Close", _close, 120))
	var scroll := ScrollContainer.new()
	scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	right.add_child(scroll)
	_craft_box = VBoxContainer.new()
	_craft_box.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	scroll.add_child(_craft_box)

func open(p: Player) -> void:
	player = p
	if not player.inv.changed.is_connected(_refresh):
		player.inv.changed.connect(_refresh)
	_picked = -1
	_stations = {}
	for st in [Items.ST_BENCH, Items.ST_KILN, Items.ST_FIRE]:
		_stations[st] = player.nearby_station(st)
	_stations[Items.ST_NONE] = true
	visible = true
	_refresh()

func _close() -> void:
	visible = false
	closed.emit()

func _slot_input(e: InputEvent, i: int) -> void:
	var pressed: bool = (e is InputEventMouseButton and e.pressed and e.button_index == MOUSE_BUTTON_LEFT) or (e is InputEventScreenTouch and e.pressed)
	if not pressed:
		return
	if _picked == -1:
		if player.inv.get_slot(i) != null:
			_picked = i
	else:
		if _picked != i:
			player.inv.swap(_picked, i)
		_picked = -1
	if i < Inventory.HOTBAR and _picked == -1:
		player.select_slot(i)
	_refresh()

func _stow() -> void:
	var i := _picked if _picked >= 0 else player.inv.selected
	if i < Inventory.HOTBAR:
		if not player.inv.stow(i):
			player.toast.emit("Backpack full - item discarded")
	_picked = -1
	_refresh()

func _discard() -> void:
	var i := _picked if _picked >= 0 else player.inv.selected
	player.drop_slot(i, true)
	_picked = -1
	_refresh()

func _drop_one() -> void:
	var i := _picked if _picked >= 0 else player.inv.selected
	player.drop_slot(i, false)
	if player.inv.slots[i] == null:
		_picked = -1
	_refresh()

func _refresh() -> void:
	if not visible or player == null:
		return
	for i in Inventory.SIZE:
		_slots[i].set_item(player.inv.get_slot(i))
		_slots[i].selected = i == _picked or (i == player.inv.selected and _picked == -1)
		_slots[i].modulate = Color(1, 1, 1) if i < Inventory.HOTBAR else Color(0.92, 0.92, 0.92)
		_slots[i].queue_redraw()
	if _picked >= 0:
		var s = player.inv.get_slot(_picked)
		_info.text = "%s x%d - tap another slot to move it" % [Items.name_of(s.id), s.n] if s else ""
	else:
		var h = player.inv.held()
		if h != null and Items.is_consumable(h.id):
			var v := Items.food_values(h.id)
			_info.text = "%s: +%d food, +%d water, +%d stamina" % [Items.name_of(h.id), v[0], v[1], v[2]]
		elif h != null:
			_info.text = Items.name_of(h.id)
		else:
			_info.text = ""
	_build_recipes()

func _build_recipes() -> void:
	for c in _craft_box.get_children():
		c.queue_free()
	var rows: Array = []
	for r in Items.RECIPES:
		var have := player.inv.can_craft(r)
		var station_ok: bool = _stations.get(r.station, false)
		var score := (0 if have and station_ok else (1 if have else 2))
		rows.append([score, r, have, station_ok])
	rows.sort_custom(func(a, b): return a[0] < b[0])
	for e in rows:
		var r: Dictionary = e[1]
		var ok: bool = e[2] and e[3]
		var row := PanelContainer.new()
		row.add_theme_stylebox_override("panel", UiKit.sb(Color(0.22, 0.17, 0.15, 0.9) if ok else Color(0.14, 0.12, 0.12, 0.8), 12, 0, Color.TRANSPARENT, 8))
		_craft_box.add_child(row)
		var h := HBoxContainer.new()
		row.add_child(h)
		var ic := ItemIcon.new()
		ic.custom_minimum_size = Vector2(56, 56)
		ic.set_item({"id": r.out, "n": r.n, "dur": -1})
		h.add_child(ic)
		var v := VBoxContainer.new()
		v.size_flags_horizontal = Control.SIZE_EXPAND_FILL
		v.add_theme_constant_override("separation", 2)
		h.add_child(v)
		v.add_child(UiKit.label("%s%s" % [Items.name_of(r.out), (" x%d" % r.n) if r.n > 1 else ""], 20, UiKit.TEXT if ok else UiKit.MUTED))
		var parts := []
		for id in r.needs:
			var have_n := player.inv.count(id)
			parts.append("%s %d/%d" % [Items.name_of(id), mini(have_n, r.needs[id]), r.needs[id]])
		var need := ", ".join(parts)
		if r.station != Items.ST_NONE:
			need += "   [near %s%s]" % [Items.STATION_NAMES[r.station], "" if e[3] else " - missing"]
		var nl := UiKit.label(need, 15, UiKit.MUTED if ok else Color(0.75, 0.55, 0.5))
		nl.autowrap_mode = TextServer.AUTOWRAP_WORD
		v.add_child(nl)
		var b := UiKit.button("Craft", _craft.bind(r), 110, 20)
		b.disabled = not ok
		h.add_child(b)

func _craft(r: Dictionary) -> void:
	if player.inv.craft(r):
		player.toast.emit("Crafted %s" % Items.name_of(r.out))
	_refresh()
