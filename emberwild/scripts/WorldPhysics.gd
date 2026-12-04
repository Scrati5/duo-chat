class_name WorldPhysics
extends Node3D
## Block physics and loose items: falling sand/gravel, unsupported cacti, felled trees,
## spreading water, and item pickups lying in the world.

const TICK := 0.2
const PER_TICK := 48
const DIRS := [Vector3i(1,0,0), Vector3i(-1,0,0), Vector3i(0,1,0), Vector3i(0,-1,0), Vector3i(0,0,1), Vector3i(0,0,-1)]
const SIDES := [Vector3i(1,0,0), Vector3i(-1,0,0), Vector3i(0,0,1), Vector3i(0,0,-1)]
const MAX_PICKUPS := 160
const MAX_TREE := 260

var world: VoxelWorld
var player: Player
var flow := {}            # Vector3i -> water level 1..7 for spread water (absent = source)
var _queue: Array[Vector3i] = []
var _wq: Array[Vector3i] = []      # cells that may fill with water on the next water tick
var _wqd := {}
var _queued := {}
var _t := 0.0
var _busy := false
var fallers: Array = []    # {id, pos: Vector3, vy, node}
var pickups: Array = []    # {id, n, dur, pos, vel, age, delay, node}
var trees: Array = []      # {node, t, axis, items}
var _box_mesh: BoxMesh
var _mats := {}

static func is_gravity(id: int) -> bool:
	return id == Blocks.SAND or id == Blocks.RUST_SAND or id == Blocks.GRAVEL

static func _passable(id: int) -> bool:
	return id == Blocks.AIR or id == Blocks.WATER or Blocks.RENDER[id] == Blocks.R_CROSS or id == Blocks.FIRE

func setup(w: VoxelWorld, p: Player) -> void:
	world = w
	player = p
	_box_mesh = BoxMesh.new()
	_box_mesh.size = Vector3.ONE
	world.block_changed.connect(_on_changed)

func reset() -> void:
	flow.clear()
	_queue.clear()
	_queued.clear()
	_wq.clear()
	_wqd.clear()
	for f in fallers: f.node.queue_free()
	for k in pickups: k.node.queue_free()
	for t in trees: t.node.queue_free()
	fallers.clear(); pickups.clear(); trees.clear()

func _schedule(p: Vector3i) -> void:
	if _queued.has(p):
		return
	_queued[p] = true
	_queue.append(p)

func _on_changed(p: Vector3i, old_id: int, new_id: int) -> void:
	if _busy:
		return
	if new_id != Blocks.WATER:
		flow.erase(p)
	_schedule(p)
	for d in DIRS:
		_schedule(p + d)
	if Blocks.is_log(old_id) and not Blocks.is_log(new_id):
		_try_fell(p)

# ---------------------------------------------------------------- ticking

func _process(delta: float) -> void:
	if world == null:
		return
	# Structural checks run within a small time budget every frame.
	var t0 := Time.get_ticks_usec()
	var done := 0
	while done < _queue.size() and Time.get_ticks_usec() - t0 < 1500:
		var p: Vector3i = _queue[done]
		done += 1
		_queued.erase(p)
		_check(p)
	if done > 0:
		_queue = _queue.slice(done)
	# Water advances one step per tick, so it visibly flows.
	_t += delta
	if _t >= TICK:
		_t = 0.0
		var n := mini(PER_TICK * 2, _wq.size())
		var batch := _wq.slice(0, n)
		_wq = _wq.slice(n)
		for p in batch:
			_wqd.erase(p)
		for p in batch:
			_flow_into(p)
	_update_fallers(delta)
	_update_trees(delta)
	_update_pickups(delta)

func _check(p: Vector3i) -> void:
	if not world.is_loaded(p.x, p.z) or p.y <= 1 or p.y >= VoxelWorld.H - 1:
		return
	var id := world.get_blockv(p)
	var below := world.get_block(p.x, p.y - 1, p.z)
	if is_gravity(id) and _passable(below):
		_busy = true
		world.set_block(p, Blocks.AIR)
		_busy = false
		_after_removed(p)
		_spawn_faller(id, p)
		return
	if id == Blocks.CACTUS and below != Blocks.CACTUS and Blocks.SOLID[below] == 0:
		world.set_block(p, Blocks.AIR)
		drop_item(Blocks.CACTUS, 1, -1, Vector3(p) + Vector3(0.5, 0.5, 0.5))
		return
	if id == Blocks.AIR or (Blocks.RENDER[id] == Blocks.R_CROSS and Blocks.WET[id] == 0):
		if _water_near(p) and not _wqd.has(p):
			_wqd[p] = true
			_wq.append(p)

func _water_near(p: Vector3i) -> bool:
	if Blocks.is_wet(world.get_block(p.x, p.y + 1, p.z)):
		return true
	for d in SIDES:
		if Blocks.is_wet(world.get_blockv(p + d)):
			return true
	return false

func _after_removed(p: Vector3i) -> void:
	_schedule(p)
	for d in DIRS:
		_schedule(p + d)

# ---------------------------------------------------------------- water

func level_of(p: Vector3i) -> int:
	return flow.get(p, 8)

func _flow_into(p: Vector3i) -> void:
	var cur := world.get_blockv(p)
	if cur != Blocks.AIR and not (Blocks.RENDER[cur] == Blocks.R_CROSS and Blocks.WET[cur] == 0):
		return
	var lvl := 0
	if Blocks.is_wet(world.get_block(p.x, p.y + 1, p.z)):
		lvl = 7
	else:
		for d in SIDES:
			var n: Vector3i = p + d
			if not Blocks.is_wet(world.get_blockv(n)):
				continue
			var under := world.get_block(n.x, n.y - 1, n.z)
			if under == Blocks.AIR:
				continue  # that water falls instead of spreading sideways
			lvl = maxi(lvl, level_of(n) - 1)
	if lvl <= 0:
		return
	world.set_block(p, Blocks.WATER)
	flow[p] = lvl

# ---------------------------------------------------------------- falling blocks

func _mat(c: Color) -> StandardMaterial3D:
	var k := c.to_html()
	if not _mats.has(k):
		var m := StandardMaterial3D.new()
		m.albedo_color = c
		m.roughness = 0.9
		_mats[k] = m
	return _mats[k]

func _spawn_faller(id: int, p: Vector3i) -> void:
	var mi := MeshInstance3D.new()
	mi.mesh = _box_mesh
	mi.material_override = _mat(Blocks.C_SIDE[id])
	add_child(mi)
	var f := {"id": id, "pos": Vector3(p.x, p.y, p.z), "vy": 0.0, "node": mi}
	mi.position = f.pos + Vector3(0.5, 0.5, 0.5)
	fallers.append(f)

func _update_fallers(delta: float) -> void:
	for i in range(fallers.size() - 1, -1, -1):
		var f: Dictionary = fallers[i]
		f.vy = maxf(f.vy - 28.0 * delta, -30.0)
		var ny: float = f.pos.y + f.vy * delta
		var cx := int(f.pos.x)
		var cz := int(f.pos.z)
		var cell := floori(ny)
		var landed := false
		if cell <= 1:
			landed = true
			cell = 1
		elif not _passable(world.get_block(cx, cell, cz)):
			landed = true
		if landed:
			var at := Vector3i(cx, cell + 1, cz)
			if _passable(world.get_blockv(at)):
				world.set_block(at, f.id)
			else:
				drop_item(f.id, 1, -1, Vector3(at) + Vector3(0.5, 0.5, 0.5))
			f.node.queue_free()
			fallers.remove_at(i)
			continue
		f.pos.y = ny
		f.node.position = f.pos + Vector3(0.5, 0.5, 0.5)

# ---------------------------------------------------------------- trees

func _try_fell(cut: Vector3i) -> void:
	# Logs still connected to the cut (above or beside it).
	var logs := {}
	var stack: Array[Vector3i] = []
	for dx in [-1, 0, 1]:
		for dz in [-1, 0, 1]:
			for dy in [0, 1]:
				var q := cut + Vector3i(dx, dy, dz)
				if q != cut and Blocks.is_log(world.get_blockv(q)):
					stack.append(q)
	if stack.is_empty():
		return
	while not stack.is_empty() and logs.size() < MAX_TREE:
		var q: Vector3i = stack.pop_back()
		if logs.has(q):
			continue
		if not Blocks.is_log(world.get_blockv(q)):
			continue
		logs[q] = true
		for dx in [-1, 0, 1]:
			for dz in [-1, 0, 1]:
				for dy in [-1, 0, 1]:
					var r := q + Vector3i(dx, dy, dz)
					if not logs.has(r) and Blocks.is_log(world.get_blockv(r)):
						stack.append(r)
	# Still standing on something? Then it doesn't fall.
	var low := 999
	for q in logs:
		low = mini(low, q.y)
		var b := world.get_block(q.x, q.y - 1, q.z)
		if Blocks.SOLID[b] == 1 and not Blocks.is_log(b) and not Blocks.is_leaves(b):
			return
	if low > cut.y + 1:
		return
	# Leaves hanging off these logs.
	var leaves := {}
	var lstack: Array = []
	for q in logs:
		for d in DIRS:
			lstack.append([q + d, 1])
	while not lstack.is_empty() and leaves.size() < MAX_TREE * 2:
		var e: Array = lstack.pop_back()
		var q: Vector3i = e[0]
		if leaves.has(q) or logs.has(q):
			continue
		if not Blocks.is_leaves(world.get_blockv(q)):
			continue
		leaves[q] = world.get_blockv(q)
		if e[1] < 4:
			for d in DIRS:
				lstack.append([q + d, e[1] + 1])
	_fell(cut, logs, leaves)

func _fell(cut: Vector3i, logs: Dictionary, leaves: Dictionary) -> void:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var pivot := Vector3(cut.x + 0.5, cut.y, cut.z + 0.5)
	var items := {}
	_busy = true
	for q in logs:
		var id := world.get_blockv(q)
		_cube(st, Vector3(q) - pivot, Blocks.C_SIDE[id], 0.84)
		items[id] = items.get(id, 0) + 1
		world.set_block(q, Blocks.AIR)
	var sticks := 0
	var fruit := 0
	for q in leaves:
		var id: int = leaves[q]
		_cube(st, Vector3(q) - pivot, Blocks.C_SIDE[id], 1.0)
		world.set_block(q, Blocks.AIR)
		if randf() < 0.08: sticks += 1
		if id == Blocks.LEAVES_ASH and randf() < 0.05: fruit += 1
	_busy = false
	for q in logs: _after_removed(q)
	for q in leaves: _after_removed(q)
	if sticks > 0: items[Items.STICK] = sticks
	if fruit > 0: items[Items.ASHFRUIT] = fruit
	st.generate_normals()
	var mi := MeshInstance3D.new()
	mi.mesh = st.commit()
	var m := StandardMaterial3D.new()
	m.vertex_color_use_as_albedo = true
	m.roughness = 0.9
	mi.material_override = m
	var node := Node3D.new()
	node.position = pivot
	add_child(node)
	node.add_child(mi)
	# Topple away from the player.
	var away := Vector3(pivot.x - player.pos.x, 0, pivot.z - player.pos.z)
	if away.length() < 0.1:
		away = Vector3(1, 0, 0)
	away = away.normalized()
	var axis := Vector3.UP.cross(away).normalized()
	trees.append({"node": node, "t": 0.0, "axis": axis, "items": items, "dir": away, "h": logs.size()})

func _cube(st: SurfaceTool, o: Vector3, c: Color, s: float) -> void:
	var a := (1.0 - s) * 0.5
	var mn := o + Vector3(a, a, a)
	var mx := o + Vector3(1 - a, 1 - a, 1 - a)
	st.set_color(c)
	var v := [Vector3(mn.x, mn.y, mn.z), Vector3(mx.x, mn.y, mn.z), Vector3(mx.x, mx.y, mn.z), Vector3(mn.x, mx.y, mn.z),
		Vector3(mn.x, mn.y, mx.z), Vector3(mx.x, mn.y, mx.z), Vector3(mx.x, mx.y, mx.z), Vector3(mn.x, mx.y, mx.z)]
	for f in [[0, 3, 2, 1], [4, 5, 6, 7], [0, 4, 7, 3], [1, 2, 6, 5], [3, 7, 6, 2], [0, 1, 5, 4]]:
		for k in [0, 1, 2, 0, 2, 3]:
			st.add_vertex(v[f[k]])

func _update_trees(delta: float) -> void:
	for i in range(trees.size() - 1, -1, -1):
		var t: Dictionary = trees[i]
		t.t += delta
		var k := clampf(t.t / 1.6, 0.0, 1.0)
		var ang := k * k * (PI / 2 - 0.08)
		t.node.basis = Basis(t.axis, ang)
		if t.t > 2.3:
			var base: Vector3 = t.node.position
			var spread: int = maxi(2, int(t.h))
			for id in t.items:
				for j in t.items[id]:
					var along := randf() * float(spread)
					drop_item(id, 1, -1, base + t.dir * along + Vector3(0, 0.6, 0), Vector3(randf_range(-1, 1), 2.5, randf_range(-1, 1)), 0.4)
			t.node.queue_free()
			trees.remove_at(i)

# ---------------------------------------------------------------- pickups

func drop_item(id: int, n: int, dur: int, at: Vector3, vel := Vector3(0, 2.0, 0), delay := 0.4) -> void:
	if id <= 0 or n <= 0:
		return
	if pickups.size() >= MAX_PICKUPS:
		var old: Dictionary = pickups.pop_front()
		old.node.queue_free()
	var node := Node3D.new()
	var vis := ItemMesh.make(id)
	vis.scale = Vector3.ONE * (0.45 if Items.is_block(id) else 0.7)
	node.add_child(vis)
	add_child(node)
	node.position = at
	if dur < 0:
		dur = Items.max_durability(id)
	pickups.append({"id": id, "n": n, "dur": dur, "pos": at, "vel": vel, "age": 0.0, "delay": delay, "node": node, "spin": randf() * TAU})

func _update_pickups(delta: float) -> void:
	var pp := player.pos + Vector3(0, 0.9, 0)
	for i in range(pickups.size() - 1, -1, -1):
		var k: Dictionary = pickups[i]
		k.age += delta
		var vel: Vector3 = k.vel
		var pos: Vector3 = k.pos
		vel.y = maxf(vel.y - 20.0 * delta, -20.0)
		var in_water := world.get_block(floori(pos.x), floori(pos.y), floori(pos.z)) == Blocks.WATER
		if in_water:
			vel.y = lerpf(vel.y, 0.8, delta * 3.0)
		var np := pos + vel * delta
		if world.is_solid(floori(np.x), floori(np.y - 0.15), floori(np.z)):
			np.y = floorf(np.y - 0.15) + 1.15
			vel = Vector3(vel.x * 0.5, 0, vel.z * 0.5) if vel.y < 0 else vel
		if world.is_solid(floori(np.x), floori(np.y), floori(np.z)):
			np.x = pos.x
			np.z = pos.z
			vel.x = 0
			vel.z = 0
		vel.x *= 1.0 - minf(delta * 2.0, 1.0)
		vel.z *= 1.0 - minf(delta * 2.0, 1.0)
		k.vel = vel
		k.pos = np
		k.spin += delta * 1.8
		var node: Node3D = k.node
		node.position = np + Vector3(0, 0.12 + sin(k.age * 2.5) * 0.06, 0)
		node.rotation.y = k.spin
		if k.age > 300.0:
			node.queue_free()
			pickups.remove_at(i)
			continue
		if k.age > k.delay and not player.dead:
			var d := np.distance_to(pp)
			if d < 1.6:
				var left: int = k.n
				if Items.max_durability(k.id) > 0:
					var free := player.inv.slots.find(null)
					if free >= 0:
						player.inv.slots[free] = {"id": k.id, "n": 1, "dur": k.dur}
						player.inv.changed.emit()
						left = 0
				else:
					left = player.inv.add(k.id, k.n)
				if left <= 0:
					node.queue_free()
					pickups.remove_at(i)
				else:
					k.n = left
			elif d < 3.0:
				k.vel += (pp - np).normalized() * delta * 18.0

# ---------------------------------------------------------------- chests

func open_chest(p: Vector3i) -> void:
	world.set_block(p, Blocks.AIR)
	spill_loot(p)

func spill_loot(p: Vector3i) -> void:
	for e in Items.chest_loot(p):
		drop_item(e[0], e[1], -1, Vector3(p) + Vector3(0.5, 0.7, 0.5), Vector3(randf_range(-1.5, 1.5), 3.5, randf_range(-1.5, 1.5)), 0.3)
