class_name VoxelWorld
extends Node3D
## Infinite chunked voxel world: threaded generation + meshing, edits, saved diffs, dynamic lights.

const CS := 16
const H := 128

class Chunk:
	var key: Vector2i
	var data: PackedByteArray
	var maxy := 0
	var generated := false
	var gen_pending := false
	var mesh_pending := false
	var dirty := true
	var version := 0
	var mi: MeshInstance3D

var seed_val := 1337
var render_dist := 8
var chunks := {}            # Vector2i -> Chunk
var mods := {}              # Vector2i -> {idx: id}
var lights := {}            # Vector3i -> block id (placed emitters)
var center := Vector2i(999999, 999999)
var focus := Vector3.ZERO

var _mutex := Mutex.new()
var _results: Array = []
var _gen_inflight := 0
var _mesh_inflight := 0
var _mesh_urgent: Array[Vector2i] = []
var _tasks: Array[int] = []
var _closing := false

var mat_opaque: ShaderMaterial
var mat_cutout: ShaderMaterial
var mat_water: ShaderMaterial

var _light_pool: Array[OmniLight3D] = []
var _light_assign: Array = []
var _light_timer := 0.0
var _time := 0.0

signal block_changed(pos: Vector3i, old_id: int, new_id: int)

func _ready() -> void:
	Blocks.init()
	Mesher.init()
	mat_opaque = ShaderMaterial.new()
	mat_opaque.shader = load("res://shaders/terrain.gdshader")
	mat_cutout = ShaderMaterial.new()
	mat_cutout.shader = load("res://shaders/foliage.gdshader")
	mat_water = ShaderMaterial.new()
	mat_water.shader = load("res://shaders/water.gdshader")
	for i in 16:
		var l := OmniLight3D.new()
		l.visible = false
		l.omni_range = 9.0
		l.light_energy = 1.6
		l.omni_attenuation = 1.3
		l.shadow_enabled = false
		l.light_color = Color(1.0, 0.68, 0.36)
		add_child(l)
		_light_pool.append(l)

func reset_world(s: int) -> void:
	for k in chunks:
		var c: Chunk = chunks[k]
		if c.mi:
			c.mi.queue_free()
	chunks.clear()
	mods.clear()
	lights.clear()
	seed_val = s
	center = Vector2i(999999, 999999)

static func chunk_key(wx: int, wz: int) -> Vector2i:
	return Vector2i(wx >> 4, wz >> 4)

func get_block(x: int, y: int, z: int) -> int:
	if y < 0:
		return Blocks.DEEPSTONE
	if y >= H:
		return Blocks.AIR
	var c: Chunk = chunks.get(Vector2i(x >> 4, z >> 4))
	if c == null or not c.generated:
		return Blocks.AIR
	return c.data[((x & 15) * CS + (z & 15)) * H + y]

func get_blockv(p: Vector3i) -> int:
	return get_block(p.x, p.y, p.z)

func is_loaded(x: int, z: int) -> bool:
	var c: Chunk = chunks.get(Vector2i(x >> 4, z >> 4))
	return c != null and c.generated

func is_solid(x: int, y: int, z: int) -> bool:
	return Blocks.SOLID[get_block(x, y, z)] == 1

func set_block(p: Vector3i, id: int) -> bool:
	if p.y <= 0 or p.y >= H:
		return false
	var key := Vector2i(p.x >> 4, p.z >> 4)
	var c: Chunk = chunks.get(key)
	if c == null or not c.generated:
		return false
	var lx := p.x & 15
	var lz := p.z & 15
	var idx := (lx * CS + lz) * H + p.y
	var old := c.data[idx]
	if old == id:
		return false
	c.data[idx] = id
	c.maxy = maxi(c.maxy, p.y + 1)
	if not mods.has(key):
		mods[key] = {}
	mods[key][idx] = id
	if Blocks.LIGHT[id] > 0.0:
		lights[p] = id
	elif lights.has(p):
		lights.erase(p)
	_mark_dirty(key, true)
	if lx == 0: _mark_dirty(key + Vector2i(-1, 0), true)
	if lx == 15: _mark_dirty(key + Vector2i(1, 0), true)
	if lz == 0: _mark_dirty(key + Vector2i(0, -1), true)
	if lz == 15: _mark_dirty(key + Vector2i(0, 1), true)
	if lx == 0 and lz == 0: _mark_dirty(key + Vector2i(-1, -1), true)
	if lx == 15 and lz == 15: _mark_dirty(key + Vector2i(1, 1), true)
	if lx == 0 and lz == 15: _mark_dirty(key + Vector2i(-1, 1), true)
	if lx == 15 and lz == 0: _mark_dirty(key + Vector2i(1, -1), true)
	_light_timer = 0.0
	block_changed.emit(p, old, id)
	return true

func _mark_dirty(key: Vector2i, urgent: bool) -> void:
	var c: Chunk = chunks.get(key)
	if c == null:
		return
	c.dirty = true
	if urgent and not _mesh_urgent.has(key):
		_mesh_urgent.append(key)

func surface_y(x: int, z: int) -> int:
	for y in range(H - 1, 0, -1):
		var b := get_block(x, y, z)
		if Blocks.SOLID[b] == 1 or b == Blocks.WATER:
			return y
	return 0

# ---------------------------------------------------------------- streaming

func update_focus(pos: Vector3) -> void:
	focus = pos
	var k := chunk_key(int(floor(pos.x)), int(floor(pos.z)))
	if k != center:
		center = k
		_unload_far()

func _exit_tree() -> void:
	_closing = true
	for t in _tasks:
		WorkerThreadPool.wait_for_task_completion(t)
	_tasks.clear()

func _prune_tasks() -> void:
	var keep: Array[int] = []
	for t in _tasks:
		if WorkerThreadPool.is_task_completed(t):
			WorkerThreadPool.wait_for_task_completion(t)
		else:
			keep.append(t)
	_tasks = keep

func _process(delta: float) -> void:
	_time += delta
	if _tasks.size() > 24:
		_prune_tasks()
	_drain_results()
	_schedule()
	_update_lights(delta)

func _schedule() -> void:
	var gen_r := render_dist + 1
	# Generation: nearest first.
	if _gen_inflight < 6:
		var best: Array = []
		for dx in range(-gen_r, gen_r + 1):
			for dz in range(-gen_r, gen_r + 1):
				var d2 := dx * dx + dz * dz
				if d2 > gen_r * gen_r + 1:
					continue
				var k := center + Vector2i(dx, dz)
				var c: Chunk = chunks.get(k)
				if c == null:
					best.append([d2, k])
		if best.size() > 0:
			best.sort_custom(func(a, b): return a[0] < b[0])
			for e in best:
				if _gen_inflight >= 6:
					break
				var k: Vector2i = e[1]
				var c := Chunk.new()
				c.key = k
				c.gen_pending = true
				chunks[k] = c
				_gen_inflight += 1
				_tasks.append(WorkerThreadPool.add_task(_gen_task.bind(k, seed_val)))
	# Urgent remeshes (player edits).
	while _mesh_urgent.size() > 0 and _mesh_inflight < 8:
		var k: Vector2i = _mesh_urgent.pop_front()
		var c: Chunk = chunks.get(k)
		if c and c.generated and c.dirty and _start_mesh(c):
			pass
	if _mesh_inflight >= 4:
		return
	var cand: Array = []
	for dx in range(-render_dist, render_dist + 1):
		for dz in range(-render_dist, render_dist + 1):
			var d2 := dx * dx + dz * dz
			if d2 > render_dist * render_dist + 1:
				continue
			var k := center + Vector2i(dx, dz)
			var c: Chunk = chunks.get(k)
			if c and c.generated and c.dirty and not c.mesh_pending:
				cand.append([d2, c])
	if cand.is_empty():
		return
	cand.sort_custom(func(a, b): return a[0] < b[0])
	for e in cand:
		if _mesh_inflight >= 4:
			break
		_start_mesh(e[1])

func _start_mesh(c: Chunk) -> bool:
	if c.mesh_pending:
		return false
	var arrs := []
	for dx in range(-1, 2):
		for dz in range(-1, 2):
			var n: Chunk = chunks.get(c.key + Vector2i(dx, dz))
			if n == null or not n.generated:
				return false
			arrs.append(n.data)
	c.dirty = false
	c.mesh_pending = true
	c.version += 1
	_mesh_inflight += 1
	_tasks.append(WorkerThreadPool.add_task(_mesh_task.bind(c.key, arrs, c.maxy, c.version)))
	return true

func _gen_task(k: Vector2i, s: int) -> void:
	var g := WorldGen.new(s)
	var r := g.generate(k.x, k.y)
	_mutex.lock()
	_results.append(["gen", k, r])
	_mutex.unlock()

func _mesh_task(k: Vector2i, arrs: Array, maxy: int, ver: int) -> void:
	var p := Mesher.build_padded(arrs)
	var m := Mesher.build(p, maxy, k.x * CS, k.y * CS)
	_mutex.lock()
	_results.append(["mesh", k, m, ver])
	_mutex.unlock()

func _drain_results() -> void:
	_mutex.lock()
	var res := _results
	_results = []
	_mutex.unlock()
	var t0 := Time.get_ticks_usec()
	var leftover: Array = []
	for r in res:
		if r[0] == "gen":
			_gen_inflight -= 1
			var c: Chunk = chunks.get(r[1])
			if c == null:
				continue
			c.data = r[2].data
			c.maxy = r[2].maxy
			var m: Dictionary = mods.get(c.key, {})
			for idx in m:
				c.data[idx] = m[idx]
				c.maxy = maxi(c.maxy, (idx % H) + 1)
			c.generated = true
			c.gen_pending = false
			c.dirty = true
			for dx in range(-1, 2):
				for dz in range(-1, 2):
					if dx != 0 or dz != 0:
						_mark_dirty(c.key + Vector2i(dx, dz), false)
		else:
			if Time.get_ticks_usec() - t0 > 6000:
				leftover.append(r)
				continue
			_mesh_inflight -= 1
			var c: Chunk = chunks.get(r[1])
			if c == null:
				continue
			c.mesh_pending = false
			if r[3] != c.version:
				continue
			_apply_mesh(c, r[2])
	if leftover.size() > 0:
		_mutex.lock()
		_results = leftover + _results
		_mutex.unlock()

func _apply_mesh(c: Chunk, m: Dictionary) -> void:
	var mesh := ArrayMesh.new()
	var mats := [mat_opaque, mat_cutout, mat_water]
	var si := 0
	for s in 3:
		if m.has(s):
			mesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, m[s])
			mesh.surface_set_material(si, mats[s])
			si += 1
	if c.mi == null:
		c.mi = MeshInstance3D.new()
		c.mi.position = Vector3(c.key.x * CS, 0, c.key.y * CS)
		add_child(c.mi)
		# Grass/flowers: separate instance that casts no shadows (avoids noisy, flickering ground shadows).
		var pm := MeshInstance3D.new()
		pm.name = "Plants"
		pm.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		pm.visibility_range_end = 64.0
		pm.visibility_range_end_margin = 8.0
		pm.visibility_range_fade_mode = GeometryInstance3D.VISIBILITY_RANGE_FADE_SELF
		c.mi.add_child(pm)
	c.mi.mesh = mesh
	var plants: MeshInstance3D = c.mi.get_node("Plants")
	if m.has(3):
		var pmesh := ArrayMesh.new()
		pmesh.add_surface_from_arrays(Mesh.PRIMITIVE_TRIANGLES, m[3])
		pmesh.surface_set_material(0, mat_cutout)
		plants.mesh = pmesh
	else:
		plants.mesh = null

func _unload_far() -> void:
	var lim := render_dist + 3
	var drop: Array = []
	for k in chunks:
		var d: Vector2i = k - center
		if absi(d.x) > lim or absi(d.y) > lim:
			drop.append(k)
	for k in drop:
		var c: Chunk = chunks[k]
		if c.gen_pending or c.mesh_pending:
			continue
		if c.mi:
			c.mi.queue_free()
		chunks.erase(k)

func is_area_ready(pos: Vector3, r: int = 1) -> bool:
	var k := chunk_key(int(floor(pos.x)), int(floor(pos.z)))
	for dx in range(-r, r + 1):
		for dz in range(-r, r + 1):
			var c: Chunk = chunks.get(k + Vector2i(dx, dz))
			if c == null or not c.generated or c.mi == null:
				return false
	return true

func loaded_count() -> int:
	var n := 0
	for k in chunks:
		if chunks[k].mi != null:
			n += 1
	return n

# ---------------------------------------------------------------- lights

func _update_lights(delta: float) -> void:
	_light_timer -= delta
	if _light_timer <= 0.0:
		_light_timer = 0.3
		var near: Array = []
		for p in lights:
			var d := (Vector3(p) - focus).length_squared()
			if d < 48.0 * 48.0:
				near.append([d, p])
		near.sort_custom(func(a, b): return a[0] < b[0])
		_light_assign = []
		for i in _light_pool.size():
			var l := _light_pool[i]
			if i < near.size():
				var p: Vector3i = near[i][1]
				var id: int = lights[p]
				l.visible = true
				l.omni_range = Blocks.LIGHT[id]
				var yoff := 0.75 if id == Blocks.TORCH else 0.6
				l.position = Vector3(p) + Vector3(0.5, yoff, 0.5)
				l.light_color = Color(1.0, 0.62, 0.3) if id != Blocks.TORCH else Color(1.0, 0.75, 0.45)
				_light_assign.append([l, id, float(i) * 1.7])
			else:
				l.visible = false
	for a in _light_assign:
		var l: OmniLight3D = a[0]
		var id: int = a[1]
		var ph: float = a[2]
		var flick := 1.0
		if id == Blocks.FIRE or id == Blocks.CAMPFIRE:
			flick = 0.8 + 0.2 * sin(_time * 13.0 + ph) * sin(_time * 7.3 + ph * 2.0)
			l.light_energy = 2.2 * flick
		else:
			l.light_energy = 1.7 + 0.08 * sin(_time * 9.0 + ph)

# ---------------------------------------------------------------- raycast

## DDA voxel raycast. Returns {} or {pos, normal, id, dist}.
func raycast(origin: Vector3, dir: Vector3, max_dist: float, hit_water := false) -> Dictionary:
	var p := Vector3i(floori(origin.x), floori(origin.y), floori(origin.z))
	var step := Vector3i(signi(int(sign(dir.x))), signi(int(sign(dir.y))), signi(int(sign(dir.z))))
	var t_delta := Vector3(
		absf(1.0 / dir.x) if dir.x != 0.0 else 1e30,
		absf(1.0 / dir.y) if dir.y != 0.0 else 1e30,
		absf(1.0 / dir.z) if dir.z != 0.0 else 1e30)
	var t_max := Vector3(
		((p.x + 1 - origin.x) if dir.x > 0 else (origin.x - p.x)) * t_delta.x,
		((p.y + 1 - origin.y) if dir.y > 0 else (origin.y - p.y)) * t_delta.y,
		((p.z + 1 - origin.z) if dir.z > 0 else (origin.z - p.z)) * t_delta.z)
	var normal := Vector3i.ZERO
	var t := 0.0
	while t <= max_dist:
		var id := get_blockv(p)
		if id != Blocks.AIR and (id != Blocks.WATER or hit_water):
			return {"pos": p, "normal": normal, "id": id, "dist": t}
		if t_max.x < t_max.y and t_max.x < t_max.z:
			p.x += step.x; t = t_max.x; t_max.x += t_delta.x; normal = Vector3i(-step.x, 0, 0)
		elif t_max.y < t_max.z:
			p.y += step.y; t = t_max.y; t_max.y += t_delta.y; normal = Vector3i(0, -step.y, 0)
		else:
			p.z += step.z; t = t_max.z; t_max.z += t_delta.z; normal = Vector3i(0, 0, -step.z)
	return {}

## Is any light-emitting block (or daylight) near this point? Used for hostile spawning.
func near_light(p: Vector3, r: float) -> bool:
	for lp in lights:
		if (Vector3(lp) - p).length_squared() < r * r:
			return true
	return false
