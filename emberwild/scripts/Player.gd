class_name Player
extends Node3D
## First/third-person survivor: voxel physics, survival stats, mining, building, interaction.

const HALF := 0.3
const HEIGHT := 1.8
const EYE := 1.62
const WALK := 4.4
const SPRINT := 7.4
const SWIM := 2.6
const GRAVITY := 26.0
const JUMP := 8.6
const REACH := 5.5

var world: VoxelWorld
var mobs: Node
var fire: Node
var gen: WorldGen
var inv := Inventory.new()

var pos := Vector3.ZERO
var vel := Vector3.ZERO
var yaw := 0.0
var pitch := 0.0
var on_ground := false
var physics: WorldPhysics
var in_water := false
var head_in_water := false
var fall_peak := 0.0
var spawn_point := Vector3.ZERO

# survival
var health := 20.0
var food := 20.0
var water := 20.0
var stamina := 100.0
var air := 10.0
var exhaustion := 0.0
var thirst_exh := 0.0
var _regen_t := 0.0
var _starve_t := 0.0
var _burn_t := 0.0
var _hurt_cd := 0.0
var _drink_cd := 0.0
var _attack_cd := 0.0
var dead := false
var god := false

# controls (written by HUD)
var move_input := Vector2.ZERO
var jump_held := false
var sprint_on := false
var break_held := false
var auto_jump := false

var sprinting := false
var r_wall_last := false
var third_person := false
var target: Dictionary = {}
var target_mob = null
var _break_pos := Vector3i(0, -999, 0)
var _break_prog := 0.0
var _bob := 0.0

var head: Node3D
var camera: Camera3D
var model: CharacterModel
var viewmodel: Node3D
var vm_item: Node3D
var vm_arm: MeshInstance3D
var _vm_swing := 0.0
var _stroke := -1.0        # 0..1 progress of a swing, -1 idle
var _mining_now := false
var _kick := 0.0
var _debris: Array[CPUParticles3D] = []
var _debris_i := 0
var highlight: MeshInstance3D
var crack: MeshInstance3D
var _crack_mat: StandardMaterial3D

signal stats_changed
signal toast(text: String)
signal hurt(amount: float)
signal died(reason: String)
signal open_crafting(station: int)

func _ready() -> void:
	head = Node3D.new()
	add_child(head)
	camera = Camera3D.new()
	camera.fov = 74.0
	camera.near = 0.05
	camera.far = 600.0
	head.add_child(camera)
	camera.current = true
	model = CharacterModel.new()
	add_child(model)
	viewmodel = Node3D.new()
	camera.add_child(viewmodel)
	viewmodel.position = Vector3(0.34, -0.33, -0.55)
	_build_highlight()
	inv.changed.connect(_on_inv_changed)

func set_look(l: Dictionary) -> void:
	model.apply(l)
	model.set_held(inv.held_id())
	_build_viewmodel(l)

func _build_viewmodel(l: Dictionary) -> void:
	for c in viewmodel.get_children():
		c.queue_free()
	var top: Dictionary = l.top
	var sleeve: bool = int(top.style) in [1, 2, 4]
	var arm_mat := StandardMaterial3D.new()
	arm_mat.albedo_color = top.a if sleeve else l.skin
	arm_mat.roughness = 0.8
	var skin := StandardMaterial3D.new()
	skin.albedo_color = l.skin
	skin.roughness = 0.6
	# Forearm pointing forward from just off-screen, fist at the end holding the item.
	vm_arm = MeshInstance3D.new()
	var cm := CapsuleMesh.new()
	cm.radius = 0.052
	cm.height = 0.6
	vm_arm.mesh = cm
	vm_arm.material_override = arm_mat
	vm_arm.rotation = Vector3(-PI / 2 + 0.5, 0.35, 0.0)
	vm_arm.position = Vector3(0.03, -0.06, -0.2)
	vm_arm.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	viewmodel.add_child(vm_arm)
	# Hand: a palm with curled fingers and a thumb wrapped around the grip.
	var hand := Node3D.new()
	hand.position = Vector3(-0.04, 0.09, -0.47)
	hand.rotation = Vector3(0.15, 0.35, -0.2)
	viewmodel.add_child(hand)
	var palm := MeshInstance3D.new()
	var pb := CapsuleMesh.new()
	pb.radius = 0.046
	pb.height = 0.15
	palm.mesh = pb
	palm.material_override = skin
	palm.rotation = Vector3(PI / 2, 0.0, 0.0)
	palm.scale = Vector3(1.25, 1.0, 0.75)
	hand.add_child(palm)
	var wrist := MeshInstance3D.new()
	var wb := CylinderMesh.new()
	wb.top_radius = 0.047
	wb.bottom_radius = 0.05
	wb.height = 0.06
	wrist.mesh = wb
	wrist.material_override = skin
	wrist.rotation = Vector3(PI / 2, 0.0, 0.0)
	wrist.position = Vector3(0.0, -0.01, 0.08)
	hand.add_child(wrist)
	# Fingers leave the front of the palm and curl down and back under the grip (back of hand faces the camera).
	for i in 4:
		var fx := -0.04 + 0.027 * i
		var k: float = [0.9, 1.0, 0.96, 0.8][i]
		var knuckle := Vector3(fx, 0.008, -0.072)
		var mid := knuckle + Vector3(0.0, -0.022, -0.04) * k
		var tip := mid + Vector3(0.0, -0.042, 0.014) * k
		_seg(hand, knuckle, mid, 0.015, skin)
		_seg(hand, mid, tip, 0.014, skin)
	var t0 := Vector3(-0.05, -0.012, -0.01)
	var t1 := Vector3(-0.062, -0.03, -0.055)
	var t2 := Vector3(-0.035, -0.04, -0.082)
	_seg(hand, t0, t1, 0.016, skin)
	_seg(hand, t1, t2, 0.014, skin)
	for n in hand.get_children():
		(n as GeometryInstance3D).cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_refresh_vm_item()

## Capsule bone between two points.
func _seg(parent: Node3D, a: Vector3, b: Vector3, r: float, mat: Material) -> void:
	var m := MeshInstance3D.new()
	var cm := CapsuleMesh.new()
	cm.radius = r
	cm.height = a.distance_to(b) + r * 2.0
	cm.radial_segments = 10
	cm.rings = 3
	m.mesh = cm
	m.material_override = mat
	m.position = (a + b) * 0.5
	m.basis = Basis(Quaternion(Vector3.UP, (b - a).normalized()))
	parent.add_child(m)

func _refresh_vm_item() -> void:
	if vm_item:
		vm_item.queue_free()
		vm_item = null
	var id := inv.held_id()
	if id > 0:
		vm_item = ItemMesh.make(id)
		vm_item.position = Vector3(-0.05, 0.12, -0.5)
		vm_item.rotation = Vector3(0.25, 0.35, 0.15) if not Items.is_block(id) else Vector3(0.2, 0.5, 0.0)
		vm_item.scale = Vector3.ONE * 0.9
		viewmodel.add_child(vm_item)

func _on_inv_changed() -> void:
	model.set_held(inv.held_id())
	_refresh_vm_item()

func select_slot(i: int) -> void:
	inv.selected = clampi(i, 0, Inventory.HOTBAR - 1)
	_on_inv_changed()
	inv.changed.emit()

func _build_highlight() -> void:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_LINES)
	var e := 0.003
	var c := [Vector3(-e,-e,-e), Vector3(1+e,-e,-e), Vector3(1+e,-e,1+e), Vector3(-e,-e,1+e),
		Vector3(-e,1+e,-e), Vector3(1+e,1+e,-e), Vector3(1+e,1+e,1+e), Vector3(-e,1+e,1+e)]
	for pair in [[0,1],[1,2],[2,3],[3,0],[4,5],[5,6],[6,7],[7,4],[0,4],[1,5],[2,6],[3,7]]:
		st.add_vertex(c[pair[0]])
		st.add_vertex(c[pair[1]])
	highlight = MeshInstance3D.new()
	highlight.mesh = st.commit()
	var m := StandardMaterial3D.new()
	m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	m.albedo_color = Color(1.0, 0.97, 0.85, 0.9)
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	highlight.material_override = m
	highlight.top_level = true
	highlight.visible = false
	add_child(highlight)
	crack = MeshInstance3D.new()
	var bm := BoxMesh.new()
	bm.size = Vector3.ONE * 1.01
	crack.mesh = bm
	_crack_mat = StandardMaterial3D.new()
	_crack_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_crack_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_crack_mat.blend_mode = BaseMaterial3D.BLEND_MODE_ADD
	_crack_mat.albedo_color = Color(0, 0, 0, 0)
	crack.material_override = _crack_mat
	crack.top_level = true
	crack.visible = false
	add_child(crack)

func look(d: Vector2) -> void:
	yaw -= d.x
	pitch = clampf(pitch - d.y, -1.55, 1.55)

func eye_pos() -> Vector3:
	return pos + Vector3(0, EYE, 0)

func look_dir() -> Vector3:
	return Vector3(-sin(yaw) * cos(pitch), sin(pitch), -cos(yaw) * cos(pitch)).normalized()

# ---------------------------------------------------------------- update

func tick(delta: float) -> void:
	if dead:
		return
	_physics(delta)
	_survival(delta)
	_update_target()
	_mining_now = false
	_mining(delta)
	_update_stroke(delta)
	_update_visuals(delta)
	_hurt_cd -= delta
	_drink_cd -= delta
	_attack_cd -= delta

func _physics(delta: float) -> void:
	var fwd := Vector3(-sin(yaw), 0, -cos(yaw))
	var right := Vector3(cos(yaw), 0, -sin(yaw))
	var mv := move_input.limit_length(1.0)
	var wish := (right * mv.x + fwd * mv.y)
	var feet_block := world.get_block(floori(pos.x), floori(pos.y + 0.4), floori(pos.z))
	in_water = Blocks.is_wet(feet_block)
	head_in_water = Blocks.is_wet(world.get_block(floori(pos.x), floori(pos.y + EYE), floori(pos.z)))
	var can_sprint := sprint_on and mv.y > 0.3 and stamina > 0.5 and not in_water
	sprinting = can_sprint and mv.length() > 0.1
	var speed := SPRINT if sprinting else WALK
	if in_water:
		speed = SWIM
	if VoxelPhysics.block_in_body(world, pos, HALF, HEIGHT, Blocks.MUD):
		speed *= 0.7
	var target_v := wish * speed
	var accel := 14.0 if on_ground else 4.0
	if in_water:
		accel = 6.0
	vel.x = move_toward(vel.x, target_v.x, accel * speed * delta)
	vel.z = move_toward(vel.z, target_v.z, accel * speed * delta)
	if in_water:
		vel.y -= GRAVITY * 0.25 * delta
		vel.y = maxf(vel.y, -3.0)
		# Swim up when jumping, or automatically float while submerged unless looking down to dive.
		if jump_held or (head_in_water and pitch > -0.45) or (in_water and r_wall_last and mv.length() > 0.3):
			vel.y = minf(vel.y + 18.0 * delta, 3.2)
		fall_peak = pos.y
	else:
		vel.y -= GRAVITY * delta
		vel.y = maxf(vel.y, -50.0)
		if jump_held and on_ground:
			_jump()
	var was_ground := on_ground
	var r := VoxelPhysics.move(world, pos, vel, delta, HALF, HEIGHT)
	pos = r.pos
	vel = r.vel
	on_ground = r.on_ground
	r_wall_last = r.hit_wall
	if r.hit_wall and on_ground and auto_jump and mv.length() > 0.3:
		# Auto-step: jump if the obstacle is only one block high.
		var ahead := pos + wish.normalized() * 0.55
		if not world.is_solid(floori(ahead.x), floori(pos.y + 1.1), floori(ahead.z)) \
				and not world.is_solid(floori(ahead.x), floori(pos.y + 2.1), floori(ahead.z)):
			_jump()
	if not on_ground:
		fall_peak = maxf(fall_peak, pos.y)
	elif not was_ground:
		var fall := fall_peak - pos.y
		if fall > 3.6 and not in_water:
			damage(floor(fall - 3.0), "fell from a height")
		fall_peak = pos.y
	else:
		fall_peak = pos.y
	if pos.y < -20:
		damage(100, "fell out of the world")
	position = pos

func _jump() -> void:
	vel.y = JUMP
	on_ground = false
	stamina = maxf(0.0, stamina - 2.5)
	exhaustion += 0.15

func _survival(delta: float) -> void:
	var biome := gen.column(floori(pos.x), floori(pos.z)).y
	var heat := 1.7 if biome == WorldGen.DESERT or biome == WorldGen.RUST else 1.0
	var moving := Vector2(vel.x, vel.z).length() > 0.5
	if sprinting and moving:
		stamina = maxf(0.0, stamina - 14.0 * delta)
		exhaustion += 0.35 * delta
		thirst_exh += 0.5 * delta
	else:
		# Stamina only regenerates while fed and hydrated; eating/drinking refills it directly.
		var rate := 0.0
		if food > 6 and water > 6:
			rate = 6.0 if not moving else 3.0
		elif food > 0 and water > 0:
			rate = 1.0
		stamina = minf(100.0, stamina + rate * delta)
	exhaustion += 0.01 * delta * (1.5 if moving else 1.0)
	thirst_exh += 0.016 * delta * heat * (1.5 if moving else 1.0)
	if exhaustion >= 1.0:
		exhaustion -= 1.0
		food = maxf(0.0, food - 1.0)
	if thirst_exh >= 1.0:
		thirst_exh -= 1.0
		water = maxf(0.0, water - 1.0)
	# Health regen / starvation
	if food >= 12 and water >= 12 and health < 20:
		_regen_t += delta
		if _regen_t > 3.0:
			_regen_t = 0.0
			health = minf(20.0, health + 1.0)
			exhaustion += 0.4
	else:
		_regen_t = 0.0
	if food <= 0 or water <= 0:
		_starve_t += delta
		if _starve_t > 4.0:
			_starve_t = 0.0
			damage(1, "starved" if food <= 0 else "died of thirst")
	# Drowning
	if head_in_water:
		air -= delta
		if air <= 0:
			air = 0
			if _hurt_cd <= 0:
				damage(2, "drowned")
	else:
		air = minf(10.0, air + delta * 4.0)
	# Fire / cactus contact
	if VoxelPhysics.block_in_body(world, pos, HALF, HEIGHT, Blocks.FIRE):
		_burn_t = 3.0
	if _burn_t > 0:
		_burn_t -= delta
		if in_water:
			_burn_t = 0
		elif _hurt_cd <= 0:
			damage(1, "burned to ash")
	if VoxelPhysics.block_in_body(world, pos - Vector3(0.05, 0, 0.05), HALF + 0.1, HEIGHT, Blocks.CACTUS) and _hurt_cd <= 0:
		damage(1, "hugged a spinecactus")
	stats_changed.emit()

func is_burning() -> bool:
	return _burn_t > 0

func damage(amount: float, reason: String, from := Vector3.INF) -> void:
	if dead or god or amount <= 0:
		return
	health -= amount
	_hurt_cd = 0.6
	hurt.emit(amount)
	if from != Vector3.INF:
		var k := (pos - from)
		k.y = 0
		k = k.normalized() * 6.0
		vel += Vector3(k.x, 4.5, k.z)
	if health <= 0:
		health = 0
		dead = true
		died.emit(reason)
	stats_changed.emit()

func respawn() -> void:
	dead = false
	health = 20
	food = 16
	water = 16
	stamina = 100
	air = 10
	_burn_t = 0
	pos = spawn_point
	vel = Vector3.ZERO
	fall_peak = pos.y
	stats_changed.emit()

# ---------------------------------------------------------------- targeting & actions

func _update_target() -> void:
	var o := camera.global_position if third_person else eye_pos()
	var d := -camera.global_transform.basis.z
	var extra := (o - eye_pos()).length() if third_person else 0.0
	target = world.raycast(o, d, REACH + extra)
	if not target.is_empty() and (Vector3(target.pos) + Vector3(0.5, 0.5, 0.5) - eye_pos()).length() > REACH + 0.8:
		target = {}
	var tdist: float = target.dist if not target.is_empty() else REACH + extra
	target_mob = mobs.ray_pick(o, d, minf(tdist, 4.0 + extra)) if mobs else null
	if target_mob:
		target = {}
	if not target.is_empty():
		highlight.visible = true
		highlight.global_position = Vector3(target.pos)
	else:
		highlight.visible = false

func _mining(delta: float) -> void:
	if not break_held or target.is_empty():
		if _break_prog > 0:
			_break_prog = 0
		crack.visible = false
		if break_held and target_mob and _attack_cd <= 0:
			attack_mob(target_mob)
		return
	var p: Vector3i = target.pos
	var id: int = target.id
	if p != _break_pos:
		_break_pos = p
		_break_prog = 0.0
	var hard := Blocks.HARD[id]
	if hard < 0:
		return
	var t := break_time(id)
	_break_prog += delta / maxf(t, 0.05)
	_mining_now = true
	crack.visible = true
	crack.global_position = Vector3(p) + Vector3(0.5, 0.5, 0.5)
	_crack_mat.albedo_color = Color(1.0, 0.95, 0.8, 0.08 + clampf(_break_prog, 0, 1) * 0.3)
	if _break_prog >= 1.0:
		_break_prog = 0.0
		crack.visible = false
		_finish_break(p, id)

func break_time(id: int) -> float:
	var hard := Blocks.HARD[id]
	var held := inv.held_id()
	var speed := 1.0
	var right_tool := Items.tool_block_type(held) == Blocks.TOOL[id] and Blocks.TOOL[id] != Blocks.T_NONE
	if right_tool:
		speed = Items.TIER_SPEED[Items.tool_tier(held) - 1]
	var t := hard * 1.5 / speed
	if Blocks.TIER[id] > 0 and (not right_tool or Items.tool_tier(held) < Blocks.TIER[id]):
		t *= 3.5
	return t

func _finish_break(p: Vector3i, id: int) -> void:
	var held := inv.held_id()
	var right_tool := Items.tool_block_type(held) == Blocks.TOOL[id]
	var can_drop := Blocks.TIER[id] == 0 or (right_tool and Items.tool_tier(held) >= Blocks.TIER[id])
	world.set_block(p, Blocks.AIR)
	# Plants sitting on the broken block pop off too.
	var above := world.get_block(p.x, p.y + 1, p.z)
	if Blocks.RENDER[above] == Blocks.R_CROSS or above == Blocks.TORCH or above == Blocks.FIRE:
		world.set_block(p + Vector3i(0, 1, 0), Blocks.AIR)
		if Blocks.DROP[above] >= 0 and above != Blocks.FIRE:
			inv.add(Blocks.DROP[above], 1)
	if Items.is_tool_item(held) and Blocks.HARD[id] > 0.1:
		if inv.wear_held():
			toast.emit("Your %s broke!" % Items.name_of(held))
	if not can_drop:
		toast.emit("Needs a better tool to collect")
		return
	var rng := randf()
	match id:
		Blocks.LEAVES_ASH:
			if rng < 0.1: _give(Items.ASHFRUIT, 1)
			elif rng < 0.2: _give(Items.STICK, 1)
		Blocks.LEAVES_FIR, Blocks.LEAVES_PALE:
			if rng < 0.12: _give(Items.STICK, 1)
		Blocks.GRAVEL:
			_give(Items.FLINT if rng < 0.25 else Blocks.GRAVEL, 1)
		Blocks.TALL_GRASS:
			if rng < 0.4: _give(Items.FIBER, 1)
		Blocks.BERRY_BUSH:
			_give(Items.DUSKBERRY, 2 + randi() % 2)
		Blocks.CACTUS:
			_give(Blocks.CACTUS, 1)
			if rng < 0.5: _give(Items.CACTUS_FLESH, 1)
		Blocks.DRY_BUSH:
			_give(Items.STICK, 1 + randi() % 2)
		Blocks.CHEST:
			if physics:
				physics.spill_loot(p)
				toast.emit("The sunken chest bursts open!")
		_:
			if Blocks.DROP[id] >= 0:
				_give(Blocks.DROP[id], 1)

func _give(id: int, n: int) -> void:
	if inv.add(id, n) > 0:
		toast.emit("Backpack full")

func use_action() -> void:
	if dead:
		return
	var held := inv.held_id()
	_start_stroke()
	if target_mob:
		if mobs.interact(target_mob, self, held):
			return
		attack_mob(target_mob)
		return
	# Water interactions
	var wt := world.raycast(eye_pos(), look_dir(), 4.0, true)
	var water_hit: bool = not wt.is_empty() and wt.id == Blocks.WATER
	if not target.is_empty():
		var id: int = target.id
		if id == Blocks.CHEST and physics:
			physics.open_chest(target.pos)
			toast.emit("You pry open the sunken chest!")
			return
		if id == Blocks.WORKBENCH or id == Blocks.KILN or (id == Blocks.CAMPFIRE and not Items.is_placeable(held)):
			open_crafting.emit(Items.ST_BENCH)
			return
		if held == Items.FIRE_STRIKER:
			var fp: Vector3i = target.pos + target.normal
			if world.get_blockv(fp) == Blocks.AIR or Blocks.RENDER[world.get_blockv(fp)] == Blocks.R_CROSS:
				fire.ignite(fp)
				if inv.wear_held():
					toast.emit("Your Fire Striker wore out")
			return
	if water_hit and (target.is_empty() or wt.dist < target.dist):
		if held == Items.CUP:
			inv.replace_held(Items.CUP_WATER)
			toast.emit("Filled cup with water")
			return
		if not Items.is_placeable(held) and not Items.is_consumable(held) and _drink_cd <= 0:
			_drink_cd = 0.7
			water = minf(20.0, water + 2.0)
			stamina = minf(100.0, stamina + 6.0)
			toast.emit("You drink from the water")
			stats_changed.emit()
			return
	if Items.is_placeable(held) and not target.is_empty():
		_place(held)
		return
	if Items.is_consumable(held):
		eat_held()

func _place(id: int) -> void:
	var tp: Vector3i = target.pos
	var cur := world.get_blockv(tp)
	var p: Vector3i
	if Blocks.RENDER[cur] == Blocks.R_CROSS and id != cur:
		p = tp
	else:
		p = tp + target.normal
	var at := world.get_blockv(p)
	if at != Blocks.AIR and at != Blocks.WATER and Blocks.RENDER[at] != Blocks.R_CROSS:
		return
	var lift := false
	if Blocks.SOLID[id] == 1 and VoxelPhysics.box_hits_block(pos, HALF, HEIGHT, p):
		# Pillar up: a block under your feet while you're in the air lifts you onto it, if there's headroom.
		var top := float(p.y + 1)
		if on_ground or pos.y < float(p.y) + 0.05 or top - pos.y > 0.95:
			return
		var feet := Vector3(pos.x, top + 0.001, pos.z)
		for x in range(floori(feet.x - HALF), floori(feet.x + HALF) + 1):
			for z in range(floori(feet.z - HALF), floori(feet.z + HALF) + 1):
				for y in range(floori(feet.y), floori(feet.y + HEIGHT) + 1):
					if Vector3i(x, y, z) != p and world.is_solid(x, y, z):
						return
		lift = true
	if Blocks.SOLID[id] == 1 and mobs and mobs.any_in_block(p):
		return
	if Blocks.RENDER[id] == Blocks.R_CROSS or id == Blocks.TORCH or id == Blocks.CAMPFIRE:
		if Blocks.SOLID[world.get_block(p.x, p.y - 1, p.z)] == 0:
			return
	if world.set_block(p, id):
		inv.consume_held(1)
		if lift:
			pos.y = float(p.y + 1) + 0.001
			vel.y = maxf(vel.y, 0.0)

## Throw items from a slot onto the ground in front of you (one, or the whole stack).
func drop_slot(i: int, all: bool) -> void:
	var sl = inv.slots[i]
	if sl == null or physics == null:
		return
	var n: int = sl.n if all else 1
	var d := look_dir()
	var at := eye_pos() + d * 0.6 - Vector3(0, 0.3, 0)
	physics.drop_item(sl.id, n, sl.dur, at, d * 5.0 + Vector3(0, 1.5, 0), 1.5)
	sl.n -= n
	if sl.n <= 0:
		inv.slots[i] = null
	inv.changed.emit()

func eat_held() -> void:
	var held := inv.held_id()
	if not Items.is_consumable(held):
		return
	var v := Items.food_values(held)
	food = minf(20.0, food + v[0])
	water = minf(20.0, water + v[1])
	stamina = minf(100.0, stamina + v[2])
	if v[3] > 0:
		health = minf(20.0, health + v[3])
	elif v[3] < 0:
		damage(-v[3], "ate something bad")
	if held == Items.CUP_WATER or held == Items.HERB_TEA:
		inv.replace_held(Items.CUP)
	else:
		inv.consume_held(1)
	toast.emit("%s  +%d food  +%d water  +%d stamina" % [Items.name_of(held), v[0], v[1], v[2]])
	stats_changed.emit()

func attack_mob(m) -> void:
	if _attack_cd > 0:
		return
	_attack_cd = 0.45
	_start_stroke()
	var held := inv.held_id()
	var dmg := Items.attack_damage(held)
	if sprinting:
		dmg *= 1.3
	mobs.hit(m, dmg, pos, self)
	if Items.is_tool_item(held):
		if inv.wear_held():
			toast.emit("Your %s broke!" % Items.name_of(held))
	exhaustion += 0.1

func nearby_station(station: int) -> bool:
	if station == Items.ST_NONE:
		return true
	var c := Vector3i(floori(pos.x), floori(pos.y), floori(pos.z))
	for x in range(-4, 5):
		for y in range(-2, 4):
			for z in range(-4, 5):
				var id := world.get_block(c.x + x, c.y + y, c.z + z)
				match station:
					Items.ST_BENCH:
						if id == Blocks.WORKBENCH: return true
					Items.ST_KILN:
						if id == Blocks.KILN: return true
					Items.ST_FIRE:
						if id == Blocks.CAMPFIRE or id == Blocks.FIRE or id == Blocks.KILN: return true
	return false

# ---------------------------------------------------------------- visuals

func _update_visuals(delta: float) -> void:
	head.position = Vector3(0, EYE, 0)
	head.rotation = Vector3(pitch, yaw, 0)
	var spd := Vector2(vel.x, vel.z).length()
	model.rotation.y = yaw
	model.animate(delta, spd, not on_ground)
	model.visible = third_person
	viewmodel.visible = not third_person
	var target_fov := 84.0 if sprinting else 74.0
	camera.fov = lerpf(camera.fov, target_fov, delta * 6.0)
	if third_person:
		var back := Vector3(0.55, 0.25, 3.6)
		var desired := back
		var o := head.global_position
		var bdir := (head.global_transform.basis * back).normalized()
		var hit := world.raycast(o, bdir, back.length() + 0.3)
		if not hit.is_empty():
			desired = back * clampf((hit.dist - 0.3) / back.length(), 0.1, 1.0)
		camera.position = camera.position.lerp(desired, minf(1.0, delta * 12.0))
	else:
		camera.position = Vector3.ZERO
		if on_ground and spd > 0.5:
			_bob += delta * spd * 2.0
		var bob := Vector3(sin(_bob) * 0.012, absf(cos(_bob)) * 0.018, 0)
		camera.position = bob
		var v := _stroke_curve()
		var bob_x := sin(_bob * 0.5) * 0.02
		var bob_y := -absf(sin(_bob * 0.5)) * 0.018
		viewmodel.position = Vector3(0.4 + bob_x - v.y * 0.1, -0.4 + bob_y + v.x * 0.08, -0.1 - absf(v.y) * 0.14)
		viewmodel.rotation = Vector3(v.x, v.y * 0.55, -v.y * 0.35)
		camera.rotation.x = -_kick * 0.025
	_kick = maxf(0.0, _kick - delta * 8.0)

## Returns (pitch, across) offsets of the swing: wind up, fast strike, slower recovery.
func _stroke_curve() -> Vector2:
	if _stroke < 0.0:
		return Vector2.ZERO
	var p := _stroke
	if p < 0.3:
		var k := p / 0.3
		return Vector2(0.75 * k * (2.0 - k), -0.2 * k)
	elif p < 0.48:
		var k := (p - 0.3) / 0.18
		k = k * k
		return Vector2(lerpf(0.75, -1.15, k), lerpf(-0.2, 0.9, k))
	var k := (p - 0.48) / 0.52
	k = 1.0 - (1.0 - k) * (1.0 - k)
	return Vector2(lerpf(-1.15, 0.0, k), lerpf(0.9, 0.0, k))

func _start_stroke() -> void:
	if _stroke < 0.0 or _stroke > 0.6:
		_stroke = 0.0
		model.stroke(0.0)

func _update_stroke(delta: float) -> void:
	if _mining_now and _stroke < 0.0:
		_stroke = 0.0
	if _stroke < 0.0:
		return
	var prev := _stroke
	_stroke += delta * 2.6
	if prev < 0.42 and _stroke >= 0.42:
		_impact()
	if _stroke >= 1.0:
		_stroke = 0.0 if _mining_now else -1.0
	model.stroke(_stroke if _stroke >= 0.0 else -1.0)

func _impact() -> void:
	if target.is_empty():
		return
	_kick = 1.0
	var id: int = target.id
	var p: Vector3 = Vector3(target.pos) + Vector3(0.5, 0.5, 0.5) + Vector3(target.normal) * 0.52
	if _debris.is_empty():
		for i in 4:
			var cp := CPUParticles3D.new()
			cp.emitting = false
			cp.one_shot = true
			cp.amount = 16
			cp.lifetime = 0.7
			cp.explosiveness = 0.95
			cp.direction = Vector3.UP
			cp.spread = 70.0
			cp.initial_velocity_min = 1.5
			cp.initial_velocity_max = 3.8
			cp.gravity = Vector3(0, -14, 0)
			cp.scale_amount_min = 0.5
			cp.scale_amount_max = 1.2
			var bm := BoxMesh.new()
			bm.size = Vector3.ONE * 0.07
			var mat := StandardMaterial3D.new()
			mat.vertex_color_use_as_albedo = true
			mat.roughness = 0.9
			bm.material = mat
			cp.mesh = bm
			cp.top_level = true
			add_child(cp)
			_debris.append(cp)
	var d := _debris[_debris_i]
	_debris_i = (_debris_i + 1) % _debris.size()
	d.global_position = p
	d.direction = Vector3(target.normal) + Vector3.UP * 0.5
	d.color = Blocks.C_SIDE[id] if id > 0 and id < Blocks.COUNT else Color.GRAY
	d.restart()

# ---------------------------------------------------------------- save

func to_data() -> Dictionary:
	return {"pos": [pos.x, pos.y, pos.z], "yaw": yaw, "pitch": pitch, "health": health, "food": food,
		"water": water, "stamina": stamina, "inv": inv.to_data(), "sel": inv.selected,
		"spawn": [spawn_point.x, spawn_point.y, spawn_point.z], "tp": third_person}

func from_data(d: Dictionary) -> void:
	pos = Vector3(d.pos[0], d.pos[1], d.pos[2])
	spawn_point = Vector3(d.spawn[0], d.spawn[1], d.spawn[2])
	yaw = d.yaw
	pitch = d.pitch
	health = d.health
	food = d.food
	water = d.water
	stamina = d.stamina
	third_person = d.get("tp", false)
	inv.from_data(d.inv)
	inv.selected = d.get("sel", 0)
	fall_peak = pos.y
