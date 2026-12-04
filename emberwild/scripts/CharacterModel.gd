class_name CharacterModel
extends Node3D
## Procedural "clay figurine" character built from primitives; every piece recolourable.

var look: Dictionary
var body: Node3D
var head: Node3D
var arm_l: Node3D
var arm_r: Node3D
var leg_l: Node3D
var leg_r: Node3D
var hand_r: Node3D
var cape: Node3D
var _phase := 0.0
var _swing := 0.0
var _stroke := -1.0
var _cloth_shader: Shader

func _init() -> void:
	_cloth_shader = load("res://shaders/cloth.gdshader")

func apply(l: Dictionary) -> void:
	look = l
	for c in get_children():
		c.queue_free()
	var b: float = l.build
	var hs: float = l.head
	body = Node3D.new()
	body.scale = Vector3.ONE * float(l.height)
	add_child(body)
	var skin := _std(l.skin, 0.65)
	var hairm := _std(l.hair_color, 0.75)
	# --- body
	leg_l = _pivot(body, Vector3(-0.1 * b, 0.92, 0))
	leg_r = _pivot(body, Vector3(0.1 * b, 0.92, 0))
	for leg in [leg_l, leg_r]:
		_part(leg, _capsule(0.082 * b, 0.9), skin, Vector3(0, -0.45, 0))
	_part(body, _capsule(0.19 * b, 0.66), skin, Vector3(0, 1.22, 0), Vector3(1, 1, 0.68))
	arm_l = _pivot(body, Vector3(-0.27 * b, 1.44, 0))
	arm_r = _pivot(body, Vector3(0.27 * b, 1.44, 0))
	for arm in [arm_l, arm_r]:
		_part(arm, _capsule(0.058 * b, 0.62), skin, Vector3(0, -0.29, 0))
		_part(arm, _sphere(0.062 * b), skin, Vector3(0, -0.6, 0))
	hand_r = _pivot(arm_r, Vector3(0, -0.6, -0.05))
	head = _pivot(body, Vector3(0, 1.52, 0))
	_part(head, _capsule(0.06, 0.14), skin, Vector3(0, 0.0, 0))
	_part(head, _sphere(0.165), skin, Vector3(0, 0.15, 0), Vector3(hs, hs * 1.04, hs))
	var ez := -0.15 * hs
	for sx in [-1.0, 1.0]:
		_part(head, _sphere(0.03), _std(Color(0.97, 0.97, 0.95), 0.3), Vector3(sx * 0.062 * hs, 0.17, ez))
		_part(head, _sphere(0.019), _std(l.eye_color, 0.2), Vector3(sx * 0.062 * hs, 0.17, ez - 0.018))
	_part(head, _sphere(0.025), skin, Vector3(0, 0.13, ez - 0.012))
	_part(head, _box(Vector3(0.06, 0.012, 0.01)), _std(Color(0.45, 0.22, 0.2), 0.6), Vector3(0, 0.07, ez + 0.012))
	_hair(l, hairm, hs)
	_facial(l, hairm, skin, hs)
	_clothes(l, b, hs)

func _hair(l: Dictionary, m: Material, hs: float) -> void:
	var style: int = l.hair
	if style == 0:
		return
	var cap := _part(head, _sphere(0.178, true), m, Vector3(0, 0.165, 0.012), Vector3(hs, hs * 1.05, hs))
	match style:
		2: _part(head, _box(Vector3(0.3, 0.36, 0.08)), m, Vector3(0, 0.02, 0.12) * Vector3(hs, 1, hs))
		3:
			var p := _part(head, _capsule(0.045, 0.32), m, Vector3(0, 0.08, 0.2 * hs))
			p.rotation.x = 0.4
		4:
			cap.queue_free()
			_part(head, _box(Vector3(0.05, 0.1, 0.34)), m, Vector3(0, 0.31 * hs, 0.01))
		5: _part(head, _sphere(0.075), m, Vector3(0, 0.32 * hs, 0.1 * hs))
		6:
			for i in 12:
				var a := TAU * i / 12.0
				_part(head, _sphere(0.062), m, Vector3(cos(a) * 0.14 * hs, 0.24 * hs + sin(a * 3.0) * 0.02, sin(a) * 0.14 * hs))
		7:
			for sx in [-1.0, 1.0]:
				_part(head, _capsule(0.035, 0.36), m, Vector3(sx * 0.15 * hs, 0.02, 0.05))

func _facial(l: Dictionary, hm: Material, skin: Material, hs: float) -> void:
	match int(l.facial):
		1: _part(head, _sphere(0.12), hm, Vector3(0, 0.06, -0.085 * hs), Vector3(1.0, 0.8, 0.7) * hs)
		2:
			var m := _part(head, _capsule(0.016, 0.1), hm, Vector3(0, 0.095, -0.158 * hs))
			m.rotation.z = PI / 2
		3:
			var fm := _std(Color(l.skin).darkened(0.3), 0.8)
			for i in 6:
				var sx := -1.0 if i < 3 else 1.0
				_part(head, _sphere(0.007), fm, Vector3(sx * (0.07 + (i % 3) * 0.018) * hs, 0.125 + (i % 2) * 0.012, -0.152 * hs))

func _clothes(l: Dictionary, b: float, hs: float) -> void:
	var top: Dictionary = l.top
	var tm := _cloth(top)
	var ts: int = top.style
	_part(body, _capsule(0.205 * b, 0.62), tm, Vector3(0, 1.24, 0), Vector3(1, 1, 0.7))
	var sleeve_long := ts == 1 or ts == 2 or ts == 4
	var sleeve_short := ts == 0 or ts == 5
	for arm in [arm_l, arm_r]:
		if sleeve_long:
			_part(arm, _capsule(0.07 * b, 0.6), tm, Vector3(0, -0.27, 0))
		elif sleeve_short:
			_part(arm, _capsule(0.074 * b, 0.28), tm, Vector3(0, -0.1, 0))
	if ts == 2:
		_part(head, _sphere(0.15), tm, Vector3(0, 0.02, 0.14), Vector3(1.2, 0.8, 0.8))
	if ts == 4:
		_part(body, _cone(0.21 * b, 0.33 * b, 0.62), tm, Vector3(0, 0.62, 0), Vector3(1, 1, 0.8))
	if ts == 5:
		_part(body, _cone(0.21 * b, 0.26 * b, 0.26), tm, Vector3(0, 0.92, 0), Vector3(1, 1, 0.8))
		_part(body, _box(Vector3(0.42 * b, 0.04, 0.3)), _cloth_solid(top.b), Vector3(0, 1.0, 0))
	var bot: Dictionary = l.bottom
	var bm := _cloth(bot)
	var bs: int = bot.style
	if ts != 4:
		_part(body, _capsule(0.2 * b, 0.4), bm, Vector3(0, 0.95, 0), Vector3(1, 0.6, 0.72))
	for leg in [leg_l, leg_r]:
		match bs:
			0: _part(leg, _capsule(0.096 * b, 0.86), bm, Vector3(0, -0.43, 0))
			1: _part(leg, _capsule(0.1 * b, 0.4), bm, Vector3(0, -0.17, 0))
			3: _part(leg, _capsule(0.089 * b, 0.88), bm, Vector3(0, -0.44, 0))
	if bs == 2 and ts != 4:
		_part(body, _cone(0.2 * b, 0.31 * b, 0.42), bm, Vector3(0, 0.76, 0), Vector3(1, 1, 0.85))
	var sh: Dictionary = l.shoes
	var sm := _cloth(sh)
	for leg in [leg_l, leg_r]:
		match int(sh.style):
			1: _part(leg, _box(Vector3(0.14 * b, 0.2, 0.22)), sm, Vector3(0, -0.82, -0.03))
			2: _part(leg, _box(Vector3(0.12 * b, 0.03, 0.21)), sm, Vector3(0, -0.905, -0.03))
			3:
				_part(leg, _box(Vector3(0.13 * b, 0.1, 0.23)), sm, Vector3(0, -0.865, -0.035))
				_part(leg, _box(Vector3(0.135 * b, 0.03, 0.24)), _cloth_solid(sh.b), Vector3(0, -0.905, -0.035))
	var hat: Dictionary = l.hat
	var hm := _cloth(hat)
	match int(hat.style):
		1:
			_part(head, _sphere(0.182, true), hm, Vector3(0, 0.17, 0), Vector3(hs, hs, hs))
			_part(head, _box(Vector3(0.22, 0.016, 0.14)), _cloth_solid(hat.b), Vector3(0, 0.18 * hs, -0.2 * hs))
		2:
			_part(head, _sphere(0.185, true), hm, Vector3(0, 0.16, 0), Vector3(hs, hs * 1.35, hs))
			_part(head, _sphere(0.045), _cloth_solid(hat.b), Vector3(0, 0.16 + 0.25 * hs, 0))
		3:
			_part(head, _cyl(0.36 * hs, 0.36 * hs, 0.02), hm, Vector3(0, 0.25 * hs, 0))
			_part(head, _cyl(0.15 * hs, 0.17 * hs, 0.14), hm, Vector3(0, 0.32 * hs, 0))
			_part(head, _cyl(0.172 * hs, 0.172 * hs, 0.035), _cloth_solid(hat.b), Vector3(0, 0.27 * hs, 0))
		4:
			var t := TorusMesh.new()
			t.inner_radius = 0.165 * hs
			t.outer_radius = 0.185 * hs
			_part(head, t, _std(hat.a, 0.25, 0.8), Vector3(0, 0.22 * hs, 0))
			_part(head, _sphere(0.025), _std(hat.b, 0.1, 0.3), Vector3(0, 0.23 * hs, -0.178 * hs))
		5:
			_part(head, _sphere(0.2), hm, Vector3(0, 0.17, 0.045), Vector3(hs, hs * 1.08, hs))
	var ex: Dictionary = l.extra
	var xm := _cloth(ex)
	match int(ex.style):
		1:
			cape = _pivot(body, Vector3(0, 1.46, 0.15))
			_part(cape, _box(Vector3(0.44 * b, 0.82, 0.02)), xm, Vector3(0, -0.41, 0))
			_part(body, _cyl(0.035, 0.035, 0.42 * b), _cloth_solid(ex.b), Vector3(0, 1.46, 0.1), Vector3.ONE, Vector3(0, 0, PI / 2))
		2:
			_part(body, _box(Vector3(0.3 * b, 0.36, 0.16)), xm, Vector3(0, 1.22, 0.2))
			_part(body, _box(Vector3(0.31 * b, 0.12, 0.17)), _cloth_solid(ex.b), Vector3(0, 1.36, 0.2))
		3:
			var t := TorusMesh.new()
			t.inner_radius = 0.07
			t.outer_radius = 0.14
			_part(body, t, xm, Vector3(0, 1.5, 0), Vector3(1, 1.4, 1))
			_part(body, _box(Vector3(0.08, 0.3, 0.03)), xm, Vector3(0.08, 1.33, -0.12))
		4:
			_part(body, _box(Vector3(0.08, 0.24, 0.26)), xm, Vector3(0.24 * b, 0.95, 0))
			_part(body, _box(Vector3(0.05, 0.72, 0.03)), _cloth_solid(ex.b), Vector3(0, 1.24, -0.14), Vector3.ONE, Vector3(0, 0, 0.8))

# ---------------------------------------------------------------- animation

func animate(delta: float, speed: float, airborne: bool) -> void:
	if body == null:
		return
	_phase += delta * speed * 2.2
	var amp := clampf(speed / 4.5, 0.0, 1.2) * 0.75
	if airborne:
		amp = 0.3
	var s := sin(_phase) * amp
	leg_l.rotation.x = s
	leg_r.rotation.x = -s
	arm_l.rotation.x = -s * 0.8
	if _stroke >= 0.0:
		var a := 0.0
		var p := _stroke
		if p < 0.3: a = lerpf(0.3, 2.8, p / 0.3)
		elif p < 0.48: a = lerpf(2.8, 0.35, pow((p - 0.3) / 0.18, 2.0))
		else: a = lerpf(0.35, 0.3, (p - 0.48) / 0.52)
		arm_r.rotation.x = a
		body.rotation.x = -0.12 * sin(clampf(p, 0.0, 1.0) * PI)
	else:
		arm_r.rotation.x = s * 0.8
		body.rotation.x = 0.0
	body.position.y = absf(sin(_phase)) * 0.03 * amp
	if cape:
		cape.rotation.x = 0.1 + speed * 0.06
	if speed < 0.1:
		var t := Time.get_ticks_msec() / 1000.0
		arm_l.rotation.z = -0.05 - sin(t * 1.5) * 0.02
		arm_r.rotation.z = 0.05 + sin(t * 1.5) * 0.02

func swing() -> void:
	stroke(0.0)

func stroke(p: float) -> void:
	_stroke = p

func set_held(id: int) -> void:
	if hand_r == null:
		return
	for c in hand_r.get_children():
		c.queue_free()
	if id > 0:
		var m := ItemMesh.make(id)
		m.scale = Vector3.ONE * 0.6
		m.rotation = Vector3(-PI / 2, 0, 0)
		hand_r.add_child(m)

# ---------------------------------------------------------------- helpers

func _pivot(parent: Node3D, pos: Vector3) -> Node3D:
	var n := Node3D.new()
	n.position = pos
	parent.add_child(n)
	return n

func _part(parent: Node3D, mesh: Mesh, mat: Material, pos: Vector3, scl := Vector3.ONE, rot := Vector3.ZERO) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = mesh
	mi.material_override = mat
	mi.position = pos
	mi.scale = scl
	mi.rotation = rot
	parent.add_child(mi)
	return mi

func _std(c: Color, rough: float, metal := 0.0) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = c
	m.roughness = rough
	m.metallic = metal
	return m

func _cloth(piece: Dictionary) -> ShaderMaterial:
	var m := ShaderMaterial.new()
	m.shader = _cloth_shader
	m.set_shader_parameter("color_a", piece.a)
	m.set_shader_parameter("color_b", piece.b)
	m.set_shader_parameter("pattern", int(piece.pattern))
	return m

func _cloth_solid(c: Color) -> ShaderMaterial:
	return _cloth({"a": c, "b": c, "pattern": 0})

func _capsule(r: float, h: float) -> CapsuleMesh:
	var m := CapsuleMesh.new()
	m.radius = r
	m.height = maxf(h, r * 2.0 + 0.001)
	m.radial_segments = 12
	m.rings = 4
	return m

func _sphere(r: float, hemi := false) -> SphereMesh:
	var m := SphereMesh.new()
	m.radius = r
	m.height = r * (1.0 if hemi else 2.0)
	m.is_hemisphere = hemi
	m.radial_segments = 16
	m.rings = 8
	return m

func _box(s: Vector3) -> BoxMesh:
	var m := BoxMesh.new()
	m.size = s
	return m

func _cyl(top: float, bot: float, h: float) -> CylinderMesh:
	var m := CylinderMesh.new()
	m.top_radius = top
	m.bottom_radius = bot
	m.height = h
	m.radial_segments = 16
	m.rings = 1
	return m

func _cone(top: float, bot: float, h: float) -> CylinderMesh:
	return _cyl(top, bot, h)
