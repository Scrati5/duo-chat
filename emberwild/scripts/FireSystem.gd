class_name FireSystem
extends Node3D
## Spreading fire: burns flammable blocks, chars turf, dies out, lights the area.

const MAX_FIRES := 400
const TICK := 0.25
const DIRS := [Vector3i(1,0,0), Vector3i(-1,0,0), Vector3i(0,1,0), Vector3i(0,-1,0), Vector3i(0,0,1), Vector3i(0,0,-1)]

var world: VoxelWorld
var fires := {}          # Vector3i -> remaining life (s)
var _t := 0.0
var _mm: MultiMeshInstance3D
var _dirty := true

func setup(w: VoxelWorld) -> void:
	world = w
	_mm = MultiMeshInstance3D.new()
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.use_custom_data = true
	mm.mesh = _cross_mesh()
	_mm.multimesh = mm
	_mm.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var mat := ShaderMaterial.new()
	mat.shader = load("res://shaders/fire.gdshader")
	_mm.material_override = mat
	add_child(_mm)

func _cross_mesh() -> ArrayMesh:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for q in [[Vector3(0.05, 0, 0.05), Vector3(0.95, 0, 0.95)], [Vector3(0.95, 0, 0.05), Vector3(0.05, 0, 0.95)],
			[Vector3(0.5, 0, 0.0), Vector3(0.5, 0, 1.0)], [Vector3(0.0, 0, 0.5), Vector3(1.0, 0, 0.5)]]:
		var a: Vector3 = q[0] - Vector3(0.5, 0, 0.5)
		var b: Vector3 = q[1] - Vector3(0.5, 0, 0.5)
		var h := Vector3(0, 1.1, 0)
		var vs := [a, b, b + h, a + h]
		var uvs := [Vector2(0, 1), Vector2(1, 1), Vector2(1, 0), Vector2(0, 0)]
		for i in [0, 2, 1, 0, 3, 2]:
			st.set_uv(uvs[i])
			st.add_vertex(vs[i])
	return st.commit()

func ignite(p: Vector3i) -> bool:
	if fires.size() >= MAX_FIRES:
		return false
	var cur := world.get_blockv(p)
	if cur != Blocks.AIR and Blocks.RENDER[cur] != Blocks.R_CROSS:
		return false
	if world.set_block(p, Blocks.FIRE):
		fires[p] = randf_range(4.0, 9.0)
		_dirty = true
		return true
	return false

func register_existing() -> void:
	for p in world.lights:
		if world.lights[p] == Blocks.FIRE and not fires.has(p):
			fires[p] = randf_range(2.0, 6.0)
	_dirty = true

func _process(delta: float) -> void:
	_t += delta
	if _t >= TICK:
		var dt := _t
		_t = 0.0
		_tick(dt)
	if _dirty:
		_dirty = false
		_rebuild_visuals()

func _tick(dt: float) -> void:
	if fires.is_empty():
		return
	var to_remove: Array = []
	var to_ignite: Array = []
	var keys := fires.keys()
	for p in keys:
		if world.get_blockv(p) != Blocks.FIRE:
			to_remove.append(p)
			continue
		if not world.is_loaded(p.x, p.z):
			continue
		var life: float = fires[p]
		var fuel := false
		for d in DIRS:
			var n: Vector3i = p + d
			var b := world.get_blockv(n)
			if b == Blocks.WATER:
				life = -1.0
				break
			var fl := Blocks.FLAME[b]
			if fl > 0.0:
				fuel = true
				if randf() < fl * dt * 6.0:
					to_ignite.append([n, b])
		# Leap to nearby open cells that touch fuel (wildfire through grass).
		if randf() < 0.35 * dt:
			var n: Vector3i = p + Vector3i(randi_range(-1, 1), randi_range(-1, 1), randi_range(-1, 1))
			if world.get_blockv(n) == Blocks.AIR and _touches_fuel(n):
				to_ignite.append([n, Blocks.AIR])
		life -= dt * (0.5 if fuel else 1.0)
		if not fuel and Blocks.SOLID[world.get_block(p.x, p.y - 1, p.z)] == 0:
			life = minf(life, 0.5)
		fires[p] = life
		if life <= 0.0:
			to_remove.append(p)
	for p in to_remove:
		fires.erase(p)
		if world.get_blockv(p) == Blocks.FIRE:
			world.set_block(p, Blocks.AIR)
			var below := world.get_block(p.x, p.y - 1, p.z)
			if below == Blocks.GRASS or below == Blocks.SNOW:
				world.set_block(p + Vector3i(0, -1, 0), Blocks.DIRT)
		_dirty = true
	for e in to_ignite:
		if fires.size() >= MAX_FIRES:
			break
		var n: Vector3i = e[0]
		var b: int = e[1]
		if b == Blocks.GRASS:
			world.set_block(n, Blocks.DIRT)
			var up := n + Vector3i(0, 1, 0)
			var ub := world.get_blockv(up)
			if ub == Blocks.AIR or Blocks.RENDER[ub] == Blocks.R_CROSS:
				ignite(up)
		elif b == Blocks.AIR or Blocks.RENDER[b] == Blocks.R_CROSS:
			ignite(n)
		else:
			# Solid fuel burns away into flame; logs sometimes leave ash.
			if world.set_block(n, Blocks.FIRE):
				fires[n] = randf_range(5.0, 12.0) if b in [Blocks.LOG_ASH, Blocks.LOG_FIR, Blocks.LOG_PALE] else randf_range(2.0, 5.0)
				_dirty = true

func _touches_fuel(p: Vector3i) -> bool:
	for d in DIRS:
		if Blocks.FLAME[world.get_blockv(p + d)] > 0.0:
			return true
	return false

func _rebuild_visuals() -> void:
	var list: Array = []
	for p in fires:
		list.append([p, 1.0])
	for p in world.lights:
		if world.lights[p] == Blocks.CAMPFIRE:
			list.append([p, 0.7])
	var mm := _mm.multimesh
	mm.instance_count = list.size()
	for i in list.size():
		var p: Vector3i = list[i][0]
		var s: float = list[i][1]
		var t := Transform3D(Basis().scaled(Vector3(s, s, s)), Vector3(p) + Vector3(0.5, 0.05, 0.5))
		mm.set_instance_transform(i, t)
		mm.set_instance_custom_data(i, Color(randf(), 0, 0, 0))

func refresh() -> void:
	_dirty = true
