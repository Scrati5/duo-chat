class_name ItemMesh
## Small 3D representations of items for hands / first-person view.

static var _cache := {}

static func _mat(c: Color, emit := 0.0) -> StandardMaterial3D:
	var key := "%s_%s" % [c.to_html(), emit]
	if _cache.has(key):
		return _cache[key]
	var m := StandardMaterial3D.new()
	m.albedo_color = c
	m.roughness = 0.75
	if emit > 0.0:
		m.emission_enabled = true
		m.emission = c
		m.emission_energy_multiplier = emit
	_cache[key] = m
	return m

static func _box(parent: Node3D, size: Vector3, pos: Vector3, c: Color, rot := Vector3.ZERO, emit := 0.0) -> void:
	var mi := MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = size
	mi.mesh = bm
	mi.material_override = _mat(c, emit)
	mi.position = pos
	mi.rotation = rot
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	parent.add_child(mi)

static func _ball(parent: Node3D, r: float, pos: Vector3, c: Color) -> void:
	var mi := MeshInstance3D.new()
	var sm := SphereMesh.new()
	sm.radius = r
	sm.height = r * 2.0
	sm.radial_segments = 10
	sm.rings = 6
	mi.mesh = sm
	mi.material_override = _mat(c)
	mi.position = pos
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	parent.add_child(mi)

static func make(id: int) -> Node3D:
	var root := Node3D.new()
	if Items.is_tool_item(id) or id == Items.FIRE_STRIKER:
		var handle := Color(0.5, 0.35, 0.2)
		var head := Items.item_color(id)
		_box(root, Vector3(0.05, 0.5, 0.05), Vector3(0, 0, 0), handle)
		match Items.tool_kind(id):
			Items.K_PICK:
				_box(root, Vector3(0.42, 0.07, 0.07), Vector3(0, 0.22, 0), head)
				_box(root, Vector3(0.08, 0.1, 0.08), Vector3(0, 0.22, 0), head.darkened(0.2))
			Items.K_AXE:
				_box(root, Vector3(0.2, 0.18, 0.04), Vector3(0.1, 0.18, 0), head)
			Items.K_SHOVEL:
				_box(root, Vector3(0.15, 0.2, 0.03), Vector3(0, 0.33, 0), head)
			Items.K_BLADE:
				_box(root, Vector3(0.07, 0.5, 0.025), Vector3(0, 0.45, 0), head)
				_box(root, Vector3(0.2, 0.04, 0.05), Vector3(0, 0.2, 0), handle.darkened(0.3))
			_:
				_box(root, Vector3(0.12, 0.12, 0.06), Vector3(0, 0.25, 0), head)
	elif Items.is_block(id):
		if id == Blocks.TORCH:
			_box(root, Vector3(0.06, 0.45, 0.06), Vector3.ZERO, Blocks.C_SIDE[id])
			_box(root, Vector3(0.09, 0.09, 0.09), Vector3(0, 0.25, 0), Color(1.0, 0.75, 0.3), Vector3.ZERO, 3.0)
		elif Blocks.RENDER[id] == Blocks.R_CROSS:
			_box(root, Vector3(0.02, 0.3, 0.2), Vector3.ZERO, Blocks.C_TOP[id], Vector3(0, 0.8, 0))
			_box(root, Vector3(0.02, 0.3, 0.2), Vector3.ZERO, Blocks.C_TOP[id], Vector3(0, -0.8, 0))
		else:
			_box(root, Vector3(0.28, 0.28, 0.28), Vector3.ZERO, Blocks.C_SIDE[id], Vector3(0.3, 0.6, 0))
	else:
		var c := Items.item_color(id)
		match id:
			Items.STICK: _box(root, Vector3(0.04, 0.4, 0.04), Vector3.ZERO, c, Vector3(0, 0, 0.4))
			Items.CUP, Items.CUP_WATER, Items.HERB_TEA:
				_box(root, Vector3(0.14, 0.18, 0.14), Vector3.ZERO, Color(0.7, 0.52, 0.32))
				if id != Items.CUP:
					_box(root, Vector3(0.11, 0.02, 0.11), Vector3(0, 0.085, 0), c)
			Items.IRON_INGOT: _box(root, Vector3(0.24, 0.08, 0.12), Vector3.ZERO, c)
			Items.RAW_MEAT, Items.COOKED_MEAT:
				_ball(root, 0.11, Vector3.ZERO, c)
				_box(root, Vector3(0.03, 0.18, 0.03), Vector3(0, -0.12, 0), Color(0.95, 0.92, 0.85))
			_: _ball(root, 0.1, Vector3.ZERO, c)
	return root
