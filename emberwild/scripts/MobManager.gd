class_name MobManager
extends Node3D
## Creatures: spawning per biome, simple AI, combat, taming and companions.

enum { HARE, FOX, MOSSBACK, TUSKER, GLOOMLING, REEFFISH, RAY, JELLY, STAG, CRAGHORN, DUNEFOWL, BOGTOAD }
const NAMES := ["Bramblehare", "Emberfox", "Mossback", "Tusker", "Gloomling", "Reeffin", "Glideray", "Driftbell",
	"Antlerstag", "Craghorn", "Dunefowl", "Bogtoad"]
#                half  height speed  hp  dmg
const STATS := [[0.25, 0.5, 4.2, 4, 0], [0.3, 0.7, 5.2, 10, 3], [0.55, 0.9, 1.6, 24, 0],
	[0.45, 0.9, 3.8, 16, 3], [0.35, 1.0, 3.4, 14, 3], [0.18, 0.25, 3.2, 3, 0], [0.5, 0.2, 2.4, 8, 0], [0.28, 0.6, 0.7, 6, 2],
	[0.4, 1.5, 5.6, 14, 0], [0.35, 0.95, 4.0, 12, 2], [0.2, 0.5, 3.0, 4, 0], [0.2, 0.3, 2.6, 3, 0]]
const TAME_FOOD := {FOX: Items.RAW_MEAT, MOSSBACK: Items.DUSKBERRY, TUSKER: Items.ASHFRUIT, DUNEFOWL: Items.FIBER, STAG: Items.ASHFRUIT}
const TAME_CHANCE := {FOX: 0.35, MOSSBACK: 0.5, TUSKER: 0.3, DUNEFOWL: 0.5, STAG: 0.2}
const PET_NAMES := ["Pip", "Cinder", "Moss", "Bramble", "Juniper", "Flint", "Sorrel", "Tansy", "Rook", "Ember",
	"Thistle", "Clover", "Nettle", "Wren", "Basil", "Pebble"]

class Mob:
	var type := 0
	var pos := Vector3.ZERO
	var vel := Vector3.ZERO
	var yaw := 0.0
	var hp := 10.0
	var on_ground := false
	var tamed := false
	var sitting := false
	var pet_name := ""
	var wander_t := 0.0
	var wander_to := Vector3.ZERO
	var fear_t := 0.0
	var anger_t := 0.0
	var attack_cd := 0.0
	var flash := 0.0
	var burn_t := 0.0
	var foe: Mob = null
	var node: Node3D
	var legs: Array = []
	var phase := 0.0
	var mats: Array = []
	var was_glowing := false
	var shadow: MeshInstance3D

var world: VoxelWorld
var player: Player
var day_night: Node
var mobs: Array[Mob] = []
var _spawn_t := 0.0
var _rng := RandomNumberGenerator.new()

static func is_aquatic(t: int) -> bool:
	return t == REEFFISH or t == RAY or t == JELLY

signal toast(text: String)

func setup(w: VoxelWorld, p: Player, dn: Node) -> void:
	world = w
	player = p
	day_night = dn
	_rng.randomize()

func _process(delta: float) -> void:
	if world == null or player == null:
		return
	_spawn_t -= delta
	if _spawn_t <= 0:
		_spawn_t = 1.5
		_try_spawn()
	var remove: Array[Mob] = []
	for m in mobs:
		if not world.is_loaded(floori(m.pos.x), floori(m.pos.z)):
			if not m.tamed:
				remove.append(m)
			continue
		_ai(m, delta)
		_animate(m, delta)
		if not m.tamed and m.pos.distance_squared_to(player.pos) > 80.0 * 80.0:
			remove.append(m)
		elif m.hp <= 0:
			remove.append(m)
	for m in remove:
		_free(m)

func _free(m: Mob) -> void:
	mobs.erase(m)
	if m.node:
		m.node.queue_free()
	if m.shadow:
		m.shadow.queue_free()

# ---------------------------------------------------------------- spawning

func _try_spawn() -> void:
	var night: bool = day_night.is_night()
	var passive := 0
	var hostile := 0
	var aquatic := 0
	for m in mobs:
		if m.type == GLOOMLING: hostile += 1
		elif is_aquatic(m.type): aquatic += 1
		elif not m.tamed: passive += 1
	var want_hostile := night and hostile < 7
	if passive >= 12 and not want_hostile:
		return
	var a := _rng.randf() * TAU
	var r := _rng.randf_range(18.0, 40.0)
	var x := floori(player.pos.x + cos(a) * r)
	var z := floori(player.pos.z + sin(a) * r)
	if not world.is_loaded(x, z):
		return
	var y := world.surface_y(x, z)
	var ground := world.get_block(x, y, z)
	if ground == Blocks.WATER:
		if aquatic < 12:
			_spawn_sea(x, y, z, night)
		return
	if ground == Blocks.WATER or Blocks.SOLID[ground] == 0 or ground == Blocks.LEAVES_ASH or ground == Blocks.LEAVES_FIR or ground == Blocks.LEAVES_PALE:
		return
	var p := Vector3(x + 0.5, y + 1.0, z + 0.5)
	if want_hostile and _rng.randf() < 0.6:
		if not world.near_light(p, 10.0):
			spawn(GLOOMLING, p)
		return
	if passive >= 12:
		return
	var biome := player.gen.column(x, z).y
	var opts: Array = []
	match biome:
		WorldGen.MEADOW: opts = [HARE, HARE, TUSKER, MOSSBACK, STAG, DUNEFOWL, DUNEFOWL]
		WorldGen.FOREST: opts = [HARE, FOX, FOX, TUSKER, STAG, STAG]
		WorldGen.TAIGA, WorldGen.TUNDRA: opts = [HARE, FOX, STAG, CRAGHORN]
		WorldGen.PEAKS: opts = [CRAGHORN, CRAGHORN]
		WorldGen.MARSH: opts = [MOSSBACK, MOSSBACK, HARE, BOGTOAD, BOGTOAD]
		WorldGen.DESERT, WorldGen.RUST: opts = [TUSKER, HARE, DUNEFOWL]
		WorldGen.BEACH: opts = [MOSSBACK]
		_: opts = [HARE]
	var t: int = opts[_rng.randi() % opts.size()]
	var n := 1 + (_rng.randi() % 2 if t != MOSSBACK else 0)
	if t == DUNEFOWL or t == BOGTOAD:
		n += 1
	for i in n:
		spawn(t, p + Vector3(_rng.randf_range(-1.5, 1.5), 0.2, _rng.randf_range(-1.5, 1.5)))

func _spawn_sea(x: int, y: int, z: int, night: bool) -> void:
	var fl := y
	while fl > y - 48 and Blocks.is_wet(world.get_block(x, fl - 1, z)):
		fl -= 1
	if y - fl < 2:
		return
	var biome := player.gen.column(x, z).y
	var opts: Array
	match biome:
		WorldGen.REEF: opts = [REEFFISH, REEFFISH, REEFFISH, RAY]
		WorldGen.KELP_FOREST: opts = [REEFFISH, REEFFISH, JELLY]
		WorldGen.OCEAN: opts = [REEFFISH, RAY, JELLY] if not night else [JELLY, JELLY, REEFFISH]
		WorldGen.FROZEN_OCEAN: opts = [JELLY]
		_: opts = [REEFFISH]
	var t: int = opts[_rng.randi() % opts.size()]
	var n := (2 + _rng.randi() % 4) if t == REEFFISH else 1
	var cy := _rng.randf_range(fl + 0.5, y - 0.8)
	for i in n:
		spawn(t, Vector3(x + _rng.randf_range(0.2, 0.8), cy + _rng.randf_range(-0.4, 0.4), z + _rng.randf_range(0.2, 0.8)))

func spawn(t: int, p: Vector3) -> Mob:
	var m := Mob.new()
	m.type = t
	m.pos = p
	m.hp = STATS[t][3]
	m.yaw = _rng.randf() * TAU
	m.wander_t = _rng.randf() * 3.0
	m.wander_to = p
	_build(m)
	mobs.append(m)
	return m

# ---------------------------------------------------------------- AI

func _ai(m: Mob, delta: float) -> void:
	if is_aquatic(m.type):
		_swim(m, delta)
		return
	var st: Array = STATS[m.type]
	var half: float = st[0]
	var hgt: float = st[1]
	var spd: float = st[2]
	m.attack_cd -= delta
	m.fear_t -= delta
	m.anger_t -= delta
	m.flash = maxf(0.0, m.flash - delta * 3.0)
	var goal := Vector3.INF
	var run := false
	var to_player := player.pos - m.pos
	var dp := to_player.length()
	if m.type == GLOOMLING:
		if not day_night.is_night():
			m.burn_t = 1.0
		if dp < 28.0 and not player.dead:
			goal = player.pos
			run = true
			if dp < 1.5 and m.attack_cd <= 0 and absf(to_player.y) < 1.8:
				m.attack_cd = 1.1
				player.damage(STATS[m.type][4], "was drained by a Gloomling", m.pos)
	elif m.tamed:
		if m.foe and (m.foe.hp <= 0 or not mobs.has(m.foe)):
			m.foe = null
		if m.foe == null and m.type != MOSSBACK:
			for o in mobs:
				if o.type == GLOOMLING and o.pos.distance_squared_to(m.pos) < 100.0:
					m.foe = o
					break
		if m.sitting:
			goal = Vector3.INF
		elif m.foe:
			goal = m.foe.pos
			run = true
			if m.foe.pos.distance_to(m.pos) < 1.6 and m.attack_cd <= 0:
				m.attack_cd = 0.9
				hit(m.foe, 4.0, m.pos, null)
		elif dp > 20.0:
			m.pos = player.pos + Vector3(1, 0.5, 1)
		elif dp > 3.5:
			goal = player.pos
			run = dp > 7.0
	elif m.anger_t > 0 and (m.type == TUSKER or m.type == CRAGHORN):
		goal = player.pos
		run = true
		if dp < 1.7 and m.attack_cd <= 0:
			m.attack_cd = 1.2
			player.damage(STATS[m.type][4], "was gored by a Tusker" if m.type == TUSKER else "was butted by a Craghorn", m.pos)
	elif m.fear_t > 0 or (m.type == HARE and dp < 5.0 and player.sprinting) or (m.type == FOX and dp < 4.0 and not m.tamed) \
			or (m.type == STAG and dp < 9.0) or (m.type == DUNEFOWL and dp < 2.5) or (m.type == BOGTOAD and dp < 2.0):
		goal = m.pos - to_player.normalized() * 8.0
		run = true
	else:
		m.wander_t -= delta
		if m.wander_t <= 0:
			m.wander_t = _rng.randf_range(3.0, 8.0)
			if _rng.randf() < 0.6:
				m.wander_to = m.pos + Vector3(_rng.randf_range(-8, 8), 0, _rng.randf_range(-8, 8))
			else:
				m.wander_to = m.pos
		goal = m.wander_to
	# Fire hurts and scares
	if VoxelPhysics.block_in_body(world, m.pos, half, hgt, Blocks.FIRE):
		m.burn_t = 2.5
	if m.burn_t > 0:
		m.burn_t -= delta
		if m.attack_cd < 0.6 and fmod(m.burn_t, 0.5) < delta:
			m.hp -= 1.0
			m.flash = 1.0
			if m.type != GLOOMLING:
				m.fear_t = 3.0
	var wish := Vector3.ZERO
	if goal != Vector3.INF:
		var d := goal - m.pos
		d.y = 0
		if d.length() > 0.6:
			wish = d.normalized()
	var sp := spd * (1.0 if run else 0.45)
	var in_water := world.get_block(floori(m.pos.x), floori(m.pos.y + 0.3), floori(m.pos.z)) == Blocks.WATER
	m.vel.x = move_toward(m.vel.x, wish.x * sp, 20.0 * delta)
	m.vel.z = move_toward(m.vel.z, wish.z * sp, 20.0 * delta)
	if in_water:
		m.vel.y = minf(m.vel.y + 14.0 * delta, 2.0)
	else:
		m.vel.y = maxf(m.vel.y - 26.0 * delta, -40.0)
	var r := VoxelPhysics.move(world, m.pos, m.vel, delta, half, hgt)
	m.pos = r.pos
	m.vel = r.vel
	m.on_ground = r.on_ground
	if r.hit_wall and (m.on_ground or in_water) and wish != Vector3.ZERO:
		m.vel.y = 8.0
	elif m.type == BOGTOAD and m.on_ground and wish != Vector3.ZERO:
		m.vel.y = 5.5  # toads get around in hops
	if wish != Vector3.ZERO:
		var ty := atan2(-wish.x, -wish.z)
		m.yaw = lerp_angle(m.yaw, ty, minf(1.0, delta * 8.0))
	if m.pos.y < -10:
		m.hp = 0

func _swim(m: Mob, delta: float) -> void:
	var st: Array = STATS[m.type]
	var half: float = st[0]
	var hgt: float = st[1]
	var spd: float = st[2]
	m.attack_cd -= delta
	m.fear_t -= delta
	m.flash = maxf(0.0, m.flash - delta * 3.0)
	var c := m.pos + Vector3(0, hgt * 0.5, 0)
	var wet := Blocks.is_wet(world.get_block(floori(c.x), floori(c.y), floori(c.z)))
	if not wet:
		# Stranded: flop about and slowly suffocate.
		m.vel.y = maxf(m.vel.y - 26.0 * delta, -40.0)
		m.vel.x = move_toward(m.vel.x, 0.0, 8.0 * delta)
		m.vel.z = move_toward(m.vel.z, 0.0, 8.0 * delta)
		if m.on_ground and _rng.randf() < delta * 2.5:
			m.vel += Vector3(_rng.randf_range(-2, 2), 4.0, _rng.randf_range(-2, 2))
		m.hp -= delta * 0.4
	else:
		var to_p := player.pos + Vector3(0, 1.0, 0) - c
		var dp := to_p.length()
		var flee := m.type == REEFFISH and (dp < 4.5 or m.fear_t > 0)
		var goal: Vector3
		if flee:
			goal = c - to_p.normalized() * 6.0
		else:
			m.wander_t -= delta
			if m.wander_t <= 0.0:
				m.wander_t = _rng.randf_range(2.0, 6.0)
				var cand := c + Vector3(_rng.randf_range(-7, 7), _rng.randf_range(-2, 2), _rng.randf_range(-7, 7))
				if Blocks.is_wet(world.get_block(floori(cand.x), floori(cand.y), floori(cand.z))):
					m.wander_to = cand
			goal = m.wander_to
		if m.type == JELLY and dp < 1.1 and m.attack_cd <= 0.0 and not player.dead:
			m.attack_cd = 1.6
			player.damage(STATS[m.type][4], "was stung by a Driftbell", m.pos)
		var d := goal - c
		var wish := d.normalized() if d.length() > 0.5 else Vector3.ZERO
		var sp := spd * (1.9 if flee else 1.0)
		if m.type == JELLY:
			wish.y += maxf(0.0, sin(m.phase * 1.5)) * 0.8
		m.vel = m.vel.move_toward(wish * sp, 6.0 * delta)
		var ahead := c + m.vel.normalized() * (half + 0.4)
		if m.vel.length() > 0.05 and not Blocks.is_wet(world.get_block(floori(ahead.x), floori(ahead.y), floori(ahead.z))):
			m.vel = -m.vel * 0.4
			m.wander_t = 0.0
			m.wander_to = c - m.vel
	var r := VoxelPhysics.move(world, m.pos, m.vel, delta, half, hgt)
	m.pos = r.pos
	m.vel = r.vel
	m.on_ground = r.on_ground
	var hv := Vector2(m.vel.x, m.vel.z)
	if hv.length() > 0.1 and m.type != JELLY:
		m.yaw = lerp_angle(m.yaw, atan2(-m.vel.x, -m.vel.z), minf(1.0, delta * 5.0))
	if m.pos.y < -10:
		m.hp = 0

func _animate(m: Mob, delta: float) -> void:
	if m.shadow:
		var gy := floori(m.pos.y + 0.2)
		var k := 0
		while k < 6 and not world.is_solid(floori(m.pos.x), gy - 1, floori(m.pos.z)):
			gy -= 1
			k += 1
		m.shadow.visible = k < 6
		var hgt := m.pos.y - float(gy)
		m.shadow.position = Vector3(m.pos.x, float(gy) + 0.03, m.pos.z)
		m.shadow.scale = Vector3.ONE * clampf(1.0 - hgt * 0.25, 0.4, 1.0)
	var spd := Vector2(m.vel.x, m.vel.z).length()
	m.phase += delta * (spd * 3.0 + 0.5)
	m.node.position = m.pos
	m.node.rotation.y = m.yaw
	var amp := clampf(spd / 3.0, 0.0, 1.0) * 0.6
	if is_aquatic(m.type):
		m.phase += delta * 2.5
		match m.type:
			REEFFISH:
				(m.legs[0] as Node3D).rotation.y = sin(m.phase * 4.0) * (0.35 + amp)
				m.node.rotation.x = clampf(m.vel.y * 0.25, -0.6, 0.6)
			RAY:
				(m.legs[0] as Node3D).rotation.z = sin(m.phase * 1.4) * 0.35
				(m.legs[1] as Node3D).rotation.z = -sin(m.phase * 1.4) * 0.35
			JELLY:
				var pulse := sin(m.phase * 1.5)
				m.node.scale = Vector3(1.0 + pulse * 0.08, 1.0 - pulse * 0.1, 1.0 + pulse * 0.08)
				for i in m.legs.size():
					(m.legs[i] as Node3D).rotation.x = sin(m.phase * 1.2 + i) * 0.25
	else:
		for i in m.legs.size():
			var leg: Node3D = m.legs[i]
			leg.rotation.x = sin(m.phase + (PI if i % 2 == 1 else 0.0) + (PI * 0.5 if i >= 2 else 0.0)) * amp
	if m.type == GLOOMLING:
		m.node.position.y += sin(m.phase * 2.0) * 0.08 + 0.15
	if m.sitting:
		m.node.position.y -= 0.12
	var glowing := m.flash > 0.0 or m.burn_t > 0.0
	if not glowing and not m.was_glowing:
		return
	m.was_glowing = glowing
	for mat in m.mats:
		(mat as StandardMaterial3D).emission_enabled = glowing
		(mat as StandardMaterial3D).emission = Color(1, 0.1, 0.05) if m.flash > 0.0 else Color(1, 0.45, 0.1)
		(mat as StandardMaterial3D).emission_energy_multiplier = maxf(m.flash, 0.4 if m.burn_t > 0 else 0.0)

# ---------------------------------------------------------------- interaction

func ray_pick(o: Vector3, d: Vector3, max_d: float):
	var best = null
	var best_t := max_d
	for m in mobs:
		var st: Array = STATS[m.type]
		var c: Vector3 = m.pos + Vector3(0, st[1] * 0.5, 0)
		var rad: float = maxf(st[0] * 1.2, st[1] * 0.55)
		var oc := c - o
		var t := oc.dot(d)
		if t < 0 or t > best_t:
			continue
		if (oc - d * t).length() < rad:
			best = m
			best_t = t
	return best

func any_in_block(b: Vector3i) -> bool:
	for m in mobs:
		var st: Array = STATS[m.type]
		if VoxelPhysics.box_hits_block(m.pos, st[0], st[1], b):
			return true
	return false

func interact(m: Mob, p: Player, held: int) -> bool:
	if TAME_FOOD.has(m.type) and held == TAME_FOOD[m.type]:
		p.inv.consume_held(1)
		if m.tamed:
			m.hp = minf(STATS[m.type][3], m.hp + 6)
			toast.emit("%s happily eats" % m.pet_name)
			return true
		if _rng.randf() < TAME_CHANCE[m.type]:
			m.tamed = true
			m.anger_t = 0
			m.fear_t = 0
			m.pet_name = PET_NAMES[_rng.randi() % PET_NAMES.size()]
			_add_collar(m)
			toast.emit("You tamed a %s! You named it %s." % [NAMES[m.type], m.pet_name])
		else:
			toast.emit("The %s sniffs the food warily... try again" % NAMES[m.type])
			m.fear_t = 0
		return true
	if m.tamed:
		m.sitting = not m.sitting
		toast.emit("%s %s" % [m.pet_name, "sits and waits" if m.sitting else "follows you"])
		return true
	return false

func hit(m: Mob, dmg: float, from: Vector3, attacker) -> void:
	m.hp -= dmg
	m.flash = 1.0
	var k := m.pos - from
	k.y = 0
	k = k.normalized() * 5.0
	m.vel += Vector3(k.x, 4.0, k.z)
	if attacker != null and not m.tamed:
		if m.type == TUSKER or m.type == CRAGHORN:
			m.anger_t = 12.0
		elif m.type != GLOOMLING:
			m.fear_t = 6.0
	if m.hp <= 0 and attacker != null:
		_drops(m, attacker)

func _drops(m: Mob, p: Player) -> void:
	match m.type:
		HARE: p.inv.add(Items.RAW_MEAT, 1)
		FOX: p.inv.add(Items.RAW_MEAT, 1)
		MOSSBACK: p.inv.add(Items.RAW_MEAT, 2)
		TUSKER: p.inv.add(Items.RAW_MEAT, 2 + _rng.randi() % 2)
		GLOOMLING: p.inv.add(Items.EMBER_COAL, 1 + _rng.randi() % 2)
		STAG: p.inv.add(Items.RAW_MEAT, 2 + _rng.randi() % 2)
		CRAGHORN: p.inv.add(Items.RAW_MEAT, 2)
		DUNEFOWL:
			p.inv.add(Items.RAW_MEAT, 1)
			p.inv.add(Items.FIBER, 1)
		BOGTOAD:
			if _rng.randf() < 0.5: p.inv.add(Items.FIBER, 1)
		REEFFISH: p.inv.add(Items.RAW_FISH, 1)
		RAY: p.inv.add(Items.RAW_FISH, 2)
		JELLY:
			if _rng.randf() < 0.3: p.inv.add(Items.PEARL, 1)
	if m.tamed:
		toast.emit("%s was lost..." % m.pet_name)

# ---------------------------------------------------------------- visuals

func _mat(m: Mob, c: Color, rough := 0.8) -> StandardMaterial3D:
	var mat := StandardMaterial3D.new()
	mat.albedo_color = c
	mat.roughness = rough
	m.mats.append(mat)
	return mat

func _mi(parent: Node3D, mesh: Mesh, mat: Material, p: Vector3, s := Vector3.ONE, r := Vector3.ZERO) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = mesh
	mi.material_override = mat
	mi.position = p
	mi.scale = s
	mi.rotation = r
	parent.add_child(mi)
	return mi

func _sph(r: float) -> SphereMesh:
	var s := SphereMesh.new()
	s.radius = r
	s.height = r * 2
	s.radial_segments = 16
	s.rings = 8
	return s

## Glossy eye with a small white catch-light.
func _eye(m: Mob, parent: Node3D, p: Vector3, r: float, toward: Vector3) -> void:
	_mi(parent, _sph(r), _mat(m, Color(0.04, 0.03, 0.03), 0.1), p)
	var hl := StandardMaterial3D.new()
	hl.albedo_color = Color(1, 1, 1)
	hl.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_mi(parent, _sph(r * 0.32), hl, p + toward.normalized() * r * 0.8 + Vector3(0, r * 0.35, 0))

func _box(v: Vector3) -> BoxMesh:
	var b := BoxMesh.new()
	b.size = v
	return b

func _cone(r: float, h: float) -> CylinderMesh:
	var c := CylinderMesh.new()
	c.top_radius = 0.0
	c.bottom_radius = r
	c.height = h
	c.radial_segments = 8
	return c

func _leg(m: Mob, root: Node3D, p: Vector3, ln: float, w: float, mat: Material) -> void:
	var piv := Node3D.new()
	piv.position = p
	root.add_child(piv)
	_mi(piv, _box(Vector3(w, ln, w)), mat, Vector3(0, -ln * 0.5, 0))
	m.legs.append(piv)

func _build(m: Mob) -> void:
	var root := Node3D.new()
	add_child(root)
	m.node = root
	match m.type:
		HARE:
			var fur := _mat(m, Color(0.62, 0.52, 0.42))
			var belly := _mat(m, Color(0.86, 0.8, 0.7))
			var pink := _mat(m, Color(0.9, 0.62, 0.62))
			_mi(root, _sph(0.22), fur, Vector3(0, 0.3, 0.02), Vector3(1, 0.9, 1.3))
			_mi(root, _sph(0.17), belly, Vector3(0, 0.24, -0.04), Vector3(0.9, 0.8, 1.2))
			_mi(root, _sph(0.14), fur, Vector3(0, 0.45, -0.22))
			_mi(root, _sph(0.075), belly, Vector3(0, 0.41, -0.32), Vector3(1.2, 0.8, 0.8))
			_mi(root, _sph(0.022), pink, Vector3(0, 0.44, -0.355))
			for sx in [-1.0, 1.0]:
				var ear := _mi(root, _box(Vector3(0.05, 0.32, 0.1)), fur, Vector3(sx * 0.06, 0.66, -0.2), Vector3.ONE, Vector3(0.2, 0, sx * 0.25))
				_mi(ear, _box(Vector3(0.02, 0.24, 0.06)), pink, Vector3(0, 0.01, -0.035))
				_eye(m, root, Vector3(sx * 0.085, 0.48, -0.31), 0.024, Vector3(sx * 0.6, 0, -1))
				_mi(root, _sph(0.06), fur, Vector3(sx * 0.07, 0.42, -0.27))
				_mi(root, _sph(0.11), fur, Vector3(sx * 0.13, 0.25, 0.14), Vector3(0.8, 1, 1.2))
				_mi(root, _box(Vector3(0.07, 0.04, 0.16)), belly, Vector3(sx * 0.13, 0.03, 0.12))
			_mi(root, _sph(0.08), _mat(m, Color(0.95, 0.93, 0.88)), Vector3(0, 0.33, 0.3))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.2 - 0.1, 0.16, -0.12 if i < 2 else 0.14), 0.16, 0.06, fur)
		FOX:
			var fur := _mat(m, Color(0.86, 0.38, 0.15))
			var dark := _mat(m, Color(0.15, 0.1, 0.08))
			_mi(root, _box(Vector3(0.3, 0.28, 0.62)), fur, Vector3(0, 0.48, 0))
			_mi(root, _box(Vector3(0.28, 0.26, 0.26)), fur, Vector3(0, 0.62, -0.4))
			_mi(root, _box(Vector3(0.14, 0.1, 0.18)), _mat(m, Color(0.95, 0.9, 0.85)), Vector3(0, 0.56, -0.58))
			_mi(root, _sph(0.03), dark, Vector3(0, 0.59, -0.67))
			var cream := _mat(m, Color(0.96, 0.9, 0.82))
			_mi(root, _box(Vector3(0.24, 0.2, 0.2)), cream, Vector3(0, 0.42, -0.24))
			_mi(root, _box(Vector3(0.22, 0.06, 0.4)), cream, Vector3(0, 0.34, 0.0))
			_mi(root, _box(Vector3(0.22, 0.22, 0.2)), fur, Vector3(0, 0.6, -0.22), Vector3.ONE, Vector3(-0.4, 0, 0))
			for sx in [-1.0, 1.0]:
				var ear := _mi(root, _cone(0.07, 0.16), dark, Vector3(sx * 0.09, 0.82, -0.38))
				_mi(ear, _cone(0.045, 0.1), _mat(m, Color(0.95, 0.75, 0.65)), Vector3(0, -0.02, -0.03))
				_eye(m, root, Vector3(sx * 0.08, 0.67, -0.53), 0.026, Vector3(sx * 0.5, 0, -1))
				_mi(root, _box(Vector3(0.08, 0.12, 0.1)), cream, Vector3(sx * 0.13, 0.57, -0.47), Vector3.ONE, Vector3(0, sx * 0.3, sx * 0.3))
			var tail := _mi(root, _box(Vector3(0.16, 0.16, 0.5)), fur, Vector3(0, 0.55, 0.5), Vector3.ONE, Vector3(0.5, 0, 0))
			var tip := StandardMaterial3D.new()
			tip.albedo_color = Color(1.0, 0.75, 0.3)
			tip.emission_enabled = true
			tip.emission = Color(1.0, 0.5, 0.1)
			tip.emission_energy_multiplier = 1.5
			_mi(tail, _box(Vector3(0.17, 0.17, 0.14)), tip, Vector3(0, 0, 0.25))
			_mi(tail, _box(Vector3(0.2, 0.2, 0.22)), fur, Vector3(0, 0, -0.02))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.2 - 0.1, 0.34, -0.22 if i < 2 else 0.22), 0.34, 0.08, dark)
				_mi(m.legs[m.legs.size() - 1], _box(Vector3(0.1, 0.12, 0.12)), fur, Vector3(0, -0.06, 0))
		MOSSBACK:
			var skin := _mat(m, Color(0.5, 0.52, 0.45))
			var shell := _mat(m, Color(0.3, 0.45, 0.22))
			var sh := _sph(0.6)
			sh.is_hemisphere = true
			sh.height = 0.6
			_mi(root, sh, shell, Vector3(0, 0.3, 0), Vector3(1, 0.9, 1.2))
			_mi(root, _cyl(0.62, 0.62, 0.06), _mat(m, Color(0.38, 0.32, 0.22)), Vector3(0, 0.3, 0), Vector3(1, 1, 1.2))
			for i in 5:
				var a := TAU * i / 5.0
				_mi(root, _sph(0.12), _mat(m, Color(0.42, 0.62, 0.3)), Vector3(cos(a) * 0.3, 0.72, sin(a) * 0.36))
			_mi(root, _box(Vector3(0.05, 0.3, 0.05)), _mat(m, Color(0.45, 0.32, 0.2)), Vector3(0, 0.95, 0))
			_mi(root, _sph(0.14), _mat(m, Color(0.4, 0.7, 0.3)), Vector3(0, 1.13, 0))
			var plate := _mat(m, Color(0.24, 0.36, 0.17))
			for i in 8:
				var a := TAU * i / 8.0 + 0.2
				_mi(root, _sph(0.2), plate, Vector3(cos(a) * 0.45, 0.42, sin(a) * 0.55), Vector3(1, 0.35, 1), Vector3(0, -a, 0.6))
			for i in 7:
				var a := TAU * i / 7.0 + 0.5
				_mi(root, _sph(0.07), _mat(m, Color(0.48, 0.68, 0.34)), Vector3(cos(a) * 0.5, 0.58, sin(a) * 0.6))
			_mi(root, _sph(0.11), skin, Vector3(0, 0.36, -0.58))
			_mi(root, _sph(0.17), skin, Vector3(0, 0.38, -0.75), Vector3(1, 0.9, 1.1))
			_mi(root, _cone(0.07, 0.1), _mat(m, Color(0.3, 0.28, 0.22), 0.5), Vector3(0, 0.33, -0.92), Vector3(1.4, 1, 0.7), Vector3(-PI / 2, 0, 0))
			_mi(root, _cone(0.06, 0.18), skin, Vector3(0, 0.25, 0.75), Vector3.ONE, Vector3(PI / 2 + 0.3, 0, 0))
			for sx in [-1.0, 1.0]:
				_eye(m, root, Vector3(sx * 0.09, 0.44, -0.87), 0.03, Vector3(sx * 0.5, 0, -1))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.7 - 0.35, 0.3, -0.42 if i < 2 else 0.42), 0.3, 0.16, skin)
				var lg: Node3D = m.legs[m.legs.size() - 1]
				for c in 3:
					_mi(lg, _sph(0.03), _mat(m, Color(0.85, 0.82, 0.72), 0.4), Vector3((c - 1) * 0.05, -0.29, -0.08))
		TUSKER:
			var hide := _mat(m, Color(0.36, 0.25, 0.18))
			_mi(root, _box(Vector3(0.6, 0.5, 0.95)), hide, Vector3(0, 0.62, 0))
			_mi(root, _box(Vector3(0.1, 0.16, 0.8)), _mat(m, Color(0.2, 0.14, 0.1)), Vector3(0, 0.92, 0))
			_mi(root, _box(Vector3(0.46, 0.4, 0.36)), hide, Vector3(0, 0.62, -0.6))
			var snout := _mat(m, Color(0.7, 0.5, 0.45))
			_mi(root, _box(Vector3(0.24, 0.18, 0.12)), snout, Vector3(0, 0.55, -0.82))
			_mi(root, _cyl(0.1, 0.1, 0.04), _mat(m, Color(0.78, 0.58, 0.52)), Vector3(0, 0.55, -0.885), Vector3(1.1, 1, 0.8), Vector3(PI / 2, 0, 0))
			var bristle := _mat(m, Color(0.2, 0.14, 0.1))
			for i in 6:
				_mi(root, _cone(0.05, 0.14), bristle, Vector3(0, 0.98 + 0.02 * sin(i), -0.42 + i * 0.13), Vector3.ONE, Vector3(0.4, 0, 0))
			_mi(root, _box(Vector3(0.62, 0.3, 0.5)), _mat(m, Color(0.42, 0.3, 0.22)), Vector3(0, 0.5, 0.15))
			_mi(root, _cyl(0.015, 0.02, 0.25), hide, Vector3(0, 0.66, 0.55), Vector3.ONE, Vector3(-0.5, 0, 0))
			_mi(root, _sph(0.05), bristle, Vector3(0, 0.56, 0.66))
			var tusk := _mat(m, Color(0.95, 0.92, 0.82), 0.4)
			for sx in [-1.0, 1.0]:
				_mi(root, _cone(0.035, 0.22), tusk, Vector3(sx * 0.16, 0.6, -0.84), Vector3.ONE, Vector3(-0.6, 0, sx * 0.3))
				_eye(m, root, Vector3(sx * 0.14, 0.72, -0.78), 0.032, Vector3(sx * 0.5, 0, -1))
				_mi(root, _sph(0.022), _mat(m, Color(0.25, 0.15, 0.12)), Vector3(sx * 0.05, 0.55, -0.9))
				_mi(root, _box(Vector3(0.14, 0.04, 0.12)), hide, Vector3(sx * 0.25, 0.84, -0.6), Vector3.ONE, Vector3(0.2, 0, sx * 0.6))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.36 - 0.18, 0.38, -0.3 if i < 2 else 0.3), 0.38, 0.14, hide)
				_mi(m.legs[m.legs.size() - 1], _box(Vector3(0.15, 0.06, 0.15)), _mat(m, Color(0.15, 0.12, 0.1), 0.5), Vector3(0, -0.36, 0))
		GLOOMLING:
			var body := StandardMaterial3D.new()
			body.albedo_color = Color(0.12, 0.08, 0.2, 0.85)
			body.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
			body.roughness = 0.3
			m.mats.append(body)
			_mi(root, _sph(0.4), body, Vector3(0, 0.5, 0), Vector3(1, 1.15, 1))
			_mi(root, _sph(0.22), body, Vector3(0.2, 0.25, 0.15))
			_mi(root, _sph(0.2), body, Vector3(-0.18, 0.22, -0.1))
			var eye := StandardMaterial3D.new()
			eye.albedo_color = Color(0.6, 1.0, 0.9)
			eye.emission_enabled = true
			eye.emission = Color(0.4, 1.0, 0.85)
			eye.emission_energy_multiplier = 4.0
			for sx in [-1.0, 1.0]:
				_mi(root, _sph(0.06), eye, Vector3(sx * 0.13, 0.62, -0.36), Vector3(1, 1.4, 0.6))
			var core := StandardMaterial3D.new()
			core.albedo_color = Color(0.3, 0.2, 0.5)
			core.emission_enabled = true
			core.emission = Color(0.35, 0.2, 0.7)
			core.emission_energy_multiplier = 1.5
			_mi(root, _sph(0.16), core, Vector3(0, 0.5, 0))
			_mi(root, _box(Vector3(0.18, 0.03, 0.02)), eye, Vector3(0, 0.45, -0.39), Vector3.ONE, Vector3(0, 0, 0.1))
			for i in 6:
				var a := TAU * i / 6.0
				_mi(root, _cone(0.07, 0.3), body, Vector3(cos(a) * 0.25, 0.12, sin(a) * 0.25), Vector3.ONE, Vector3(PI + sin(a) * 0.3, 0, cos(a) * 0.3))
		STAG:
			var coat := _mat(m, Color(0.55, 0.36, 0.2))
			var light := _mat(m, Color(0.85, 0.75, 0.6))
			var dark := _mat(m, Color(0.18, 0.12, 0.08), 0.5)
			var antler := _mat(m, Color(0.85, 0.8, 0.68), 0.5)
			_mi(root, _box(Vector3(0.42, 0.44, 0.92)), coat, Vector3(0, 0.98, 0))
			_mi(root, _box(Vector3(0.36, 0.14, 0.7)), light, Vector3(0, 0.78, 0))
			_mi(root, _sph(0.22), coat, Vector3(0, 0.98, 0.38), Vector3(1, 1, 0.8))
			var neck := _mi(root, _box(Vector3(0.22, 0.5, 0.24)), coat, Vector3(0, 1.28, -0.42), Vector3.ONE, Vector3(-0.5, 0, 0))
			_mi(neck, _box(Vector3(0.16, 0.36, 0.06)), light, Vector3(0, 0, -0.12))
			_mi(root, _box(Vector3(0.24, 0.24, 0.34)), coat, Vector3(0, 1.52, -0.62))
			_mi(root, _box(Vector3(0.16, 0.15, 0.18)), light, Vector3(0, 1.46, -0.82))
			_mi(root, _sph(0.04), dark, Vector3(0, 1.5, -0.91))
			_mi(root, _box(Vector3(0.12, 0.1, 0.06)), _mat(m, Color(0.95, 0.95, 0.92)), Vector3(0, 1.06, 0.48))
			for sx in [-1.0, 1.0]:
				_eye(m, root, Vector3(sx * 0.12, 1.57, -0.7), 0.03, Vector3(sx, 0.1, -0.6))
				_mi(root, _box(Vector3(0.05, 0.16, 0.1)), coat, Vector3(sx * 0.16, 1.66, -0.55), Vector3.ONE, Vector3(0, 0, sx * 0.9))
				# branching antlers
				var base_p := Vector3(sx * 0.08, 1.64, -0.6)
				var a1 := _mi(root, _cyl(0.018, 0.026, 0.42), antler, base_p + Vector3(sx * 0.1, 0.18, 0.04), Vector3.ONE, Vector3(-0.25, 0, -sx * 0.5))
				_mi(a1, _cyl(0.012, 0.018, 0.2), antler, Vector3(0, 0.05, -0.08), Vector3.ONE, Vector3(-0.9, 0, 0))
				_mi(a1, _cyl(0.01, 0.016, 0.22), antler, Vector3(0, 0.2, 0), Vector3.ONE, Vector3(0, 0, sx * 0.7))
				_mi(a1, _cyl(0.008, 0.014, 0.18), antler, Vector3(0, 0.23, 0), Vector3.ONE, Vector3(-0.6, 0, -sx * 0.2))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.28 - 0.14, 0.78, -0.32 if i < 2 else 0.32), 0.78, 0.08, coat)
				_mi(m.legs[m.legs.size() - 1], _box(Vector3(0.1, 0.08, 0.11)), dark, Vector3(0, -0.74, 0))
		CRAGHORN:
			var wool := _mat(m, Color(0.88, 0.86, 0.8))
			var shag := _mat(m, Color(0.78, 0.75, 0.68))
			var horn := _mat(m, Color(0.42, 0.36, 0.28), 0.5)
			var hoof := _mat(m, Color(0.2, 0.18, 0.16), 0.5)
			_mi(root, _box(Vector3(0.4, 0.42, 0.72)), wool, Vector3(0, 0.7, 0))
			for i in 5:
				_mi(root, _box(Vector3(0.44, 0.12, 0.14)), shag, Vector3(0, 0.5, -0.28 + i * 0.14), Vector3.ONE, Vector3(0, 0, 0.05 * (i % 2)))
			_mi(root, _box(Vector3(0.24, 0.26, 0.3)), wool, Vector3(0, 0.95, -0.42))
			_mi(root, _box(Vector3(0.16, 0.14, 0.14)), shag, Vector3(0, 0.88, -0.6))
			_mi(root, _box(Vector3(0.08, 0.16, 0.06)), shag, Vector3(0, 0.75, -0.58))
			for sx in [-1.0, 1.0]:
				_eye(m, root, Vector3(sx * 0.12, 1.0, -0.52), 0.026, Vector3(sx, 0, -0.6))
				_mi(root, _box(Vector3(0.12, 0.04, 0.06)), wool, Vector3(sx * 0.17, 1.02, -0.4), Vector3.ONE, Vector3(0, 0, sx * 0.3))
				# curled horns
				for k in 4:
					var ang := k * 0.9
					_mi(root, _sph(0.055 - k * 0.008), horn, Vector3(sx * (0.1 + k * 0.025), 1.12 + sin(ang) * 0.09, -0.38 + cos(ang) * 0.1 - 0.1))
			_mi(root, _box(Vector3(0.08, 0.08, 0.08)), wool, Vector3(0, 0.82, 0.38))
			for i in 4:
				_leg(m, root, Vector3((i % 2) * 0.26 - 0.13, 0.5, -0.24 if i < 2 else 0.24), 0.5, 0.1, wool)
				_mi(m.legs[m.legs.size() - 1], _box(Vector3(0.11, 0.07, 0.11)), hoof, Vector3(0, -0.47, 0))
		DUNEFOWL:
			var feath := _mat(m, Color(0.78, 0.62, 0.42))
			var darkf := _mat(m, Color(0.45, 0.32, 0.2))
			var orange := _mat(m, Color(0.95, 0.6, 0.2), 0.5)
			var red := _mat(m, Color(0.85, 0.15, 0.12))
			_mi(root, _sph(0.17), feath, Vector3(0, 0.32, 0.02), Vector3(1, 0.9, 1.25))
			_mi(root, _sph(0.1), feath, Vector3(0, 0.52, -0.15))
			_mi(root, _cone(0.035, 0.08), orange, Vector3(0, 0.51, -0.26), Vector3.ONE, Vector3(-PI / 2, 0, 0))
			for k in 3:
				_mi(root, _box(Vector3(0.02, 0.05, 0.03)), red, Vector3(0, 0.62, -0.19 + k * 0.035))
			_mi(root, _sph(0.025), red, Vector3(0, 0.45, -0.22), Vector3(0.8, 1.4, 0.8))
			for sx in [-1.0, 1.0]:
				_eye(m, root, Vector3(sx * 0.07, 0.55, -0.2), 0.016, Vector3(sx, 0, -0.5))
				_mi(root, _sph(0.11), darkf, Vector3(sx * 0.14, 0.34, 0.02), Vector3(0.35, 0.8, 1.2))
			for k in 5:
				_mi(root, _box(Vector3(0.03, 0.22, 0.06)), darkf if k % 2 == 0 else feath, Vector3((k - 2) * 0.035, 0.46, 0.22), Vector3.ONE, Vector3(0.5, 0, (k - 2) * 0.2))
			for i in 2:
				_leg(m, root, Vector3(i * 0.12 - 0.06, 0.2, 0.02), 0.2, 0.03, orange)
				_mi(m.legs[m.legs.size() - 1], _box(Vector3(0.07, 0.015, 0.09)), orange, Vector3(0, -0.2, -0.02))
		BOGTOAD:
			var skin := _mat(m, Color(0.42, 0.5, 0.28), 0.5)
			var belly := _mat(m, Color(0.82, 0.8, 0.6), 0.5)
			var wart := _mat(m, Color(0.32, 0.38, 0.2), 0.5)
			_mi(root, _sph(0.16), skin, Vector3(0, 0.15, 0), Vector3(1.2, 0.7, 1.1))
			_mi(root, _sph(0.14), belly, Vector3(0, 0.1, -0.02), Vector3(1.1, 0.5, 1.0))
			_mi(root, _box(Vector3(0.22, 0.012, 0.02)), _mat(m, Color(0.15, 0.12, 0.1)), Vector3(0, 0.13, -0.18))
			for k in 6:
				_mi(root, _sph(0.022), wart, Vector3(_rng.randf_range(-0.12, 0.12), 0.24, _rng.randf_range(-0.05, 0.13)))
			for sx in [-1.0, 1.0]:
				_mi(root, _sph(0.05), skin, Vector3(sx * 0.08, 0.24, -0.1))
				_eye(m, root, Vector3(sx * 0.08, 0.27, -0.13), 0.03, Vector3(sx * 0.4, 0.3, -1))
				_mi(root, _sph(0.08), skin, Vector3(sx * 0.15, 0.08, 0.1), Vector3(0.7, 0.6, 1.3))
				_mi(root, _box(Vector3(0.08, 0.015, 0.1)), skin, Vector3(sx * 0.18, 0.01, 0.2))
			for i in 2:
				_leg(m, root, Vector3(i * 0.18 - 0.09, 0.1, -0.1), 0.1, 0.035, skin)
		REEFFISH:
			var schemes := [[Color(1.0, 0.5, 0.15), Color(1, 1, 1)], [Color(0.2, 0.45, 0.95), Color(1.0, 0.85, 0.2)],
				[Color(1.0, 0.85, 0.2), Color(0.2, 0.2, 0.25)], [Color(0.6, 0.3, 0.85), Color(1.0, 0.75, 0.3)]]
			var sc: Array = schemes[_rng.randi() % schemes.size()]
			var body := _mat(m, sc[0], 0.35)
			var stripe := _mat(m, sc[1], 0.35)
			_mi(root, _sph(0.12), body, Vector3(0, 0.13, 0), Vector3(0.5, 0.95, 1.5))
			_mi(root, _box(Vector3(0.125, 0.2, 0.035)), stripe, Vector3(0, 0.13, -0.04))
			_mi(root, _box(Vector3(0.11, 0.16, 0.03)), stripe, Vector3(0, 0.13, 0.08))
			_mi(root, _box(Vector3(0.015, 0.08, 0.14)), stripe, Vector3(0, 0.24, 0.02), Vector3.ONE, Vector3(-0.3, 0, 0))
			_mi(root, _box(Vector3(0.012, 0.05, 0.08)), body, Vector3(0, 0.04, 0.03))
			for sx in [-1.0, 1.0]:
				_eye(m, root, Vector3(sx * 0.045, 0.16, -0.12), 0.018, Vector3(sx, 0, -0.4))
				_mi(root, _box(Vector3(0.06, 0.012, 0.04)), stripe, Vector3(sx * 0.07, 0.11, -0.03), Vector3.ONE, Vector3(0, sx * 0.4, sx * 0.3))
			var tail := Node3D.new()
			tail.position = Vector3(0, 0.13, 0.17)
			root.add_child(tail)
			_mi(tail, _box(Vector3(0.015, 0.16, 0.12)), body, Vector3(0, 0, 0.06))
			m.legs.append(tail)
		RAY:
			var top := _mat(m, Color(0.55, 0.52, 0.45), 0.6)
			var under := _mat(m, Color(0.9, 0.88, 0.84), 0.6)
			_mi(root, _sph(0.32), top, Vector3(0, 0.1, 0), Vector3(1.0, 0.25, 1.2))
			_mi(root, _sph(0.3), under, Vector3(0, 0.08, 0), Vector3(1.0, 0.18, 1.15))
			for sx in [-1.0, 1.0]:
				var wing := Node3D.new()
				wing.position = Vector3(sx * 0.22, 0.1, 0.02)
				root.add_child(wing)
				_mi(wing, _sph(0.3), top, Vector3(sx * 0.25, 0, 0), Vector3(1.0, 0.12, 0.8))
				m.legs.append(wing)
				_eye(m, root, Vector3(sx * 0.09, 0.17, -0.25), 0.025, Vector3(sx * 0.3, 1, -0.5))
			var spot := _mat(m, Color(0.3, 0.28, 0.24), 0.6)
			for i in 6:
				_mi(root, _sph(0.035), spot, Vector3(_rng.randf_range(-0.35, 0.35), 0.17, _rng.randf_range(-0.2, 0.25)), Vector3(1, 0.3, 1))
			_mi(root, _cyl(0.008, 0.025, 0.7), top, Vector3(0, 0.1, 0.65), Vector3.ONE, Vector3(PI / 2, 0, 0))
		JELLY:
			var bell := StandardMaterial3D.new()
			var hue := Color(0.95, 0.45, 0.8) if _rng.randf() < 0.5 else Color(0.4, 0.75, 1.0)
			bell.albedo_color = Color(hue.r, hue.g, hue.b, 0.55)
			bell.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
			bell.emission_enabled = true
			bell.emission = hue
			bell.emission_energy_multiplier = 0.8
			bell.roughness = 0.2
			m.mats.append(bell)
			var dome := _sph(0.3)
			dome.is_hemisphere = true
			dome.height = 0.3
			_mi(root, dome, bell, Vector3(0, 0.45, 0), Vector3(1, 1.1, 1))
			_mi(root, _sph(0.14), bell, Vector3(0, 0.48, 0), Vector3(1, 0.7, 1))
			for i in 8:
				var a := TAU * i / 8.0
				var piv := Node3D.new()
				piv.position = Vector3(cos(a) * 0.2, 0.45, sin(a) * 0.2)
				root.add_child(piv)
				_mi(piv, _box(Vector3(0.015, 0.45, 0.015)), bell, Vector3(0, -0.22, 0))
				m.legs.append(piv)
			for i in 3:
				var a := TAU * i / 3.0
				_mi(root, _box(Vector3(0.04, 0.3, 0.012)), bell, Vector3(cos(a) * 0.05, 0.3, sin(a) * 0.05), Vector3.ONE, Vector3(0, a, 0))
	root.position = m.pos
	if not is_aquatic(m.type) and m.type != GLOOMLING:
		m.shadow = MeshInstance3D.new()
		var q := QuadMesh.new()
		var st: Array = STATS[m.type]
		q.size = Vector2.ONE * (float(st[0]) * 3.2)
		q.orientation = PlaneMesh.FACE_Y
		m.shadow.mesh = q
		m.shadow.material_override = _shadow_mat()
		m.shadow.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		add_child(m.shadow)

var _shmat: ShaderMaterial
func _shadow_mat() -> ShaderMaterial:
	if _shmat == null:
		var sh := Shader.new()
		sh.code = "shader_type spatial;\nrender_mode unshaded, blend_mix, depth_draw_never, cull_disabled;\nvoid fragment() { float d = length(UV - 0.5) * 2.0; ALBEDO = vec3(0.0); ALPHA = (1.0 - smoothstep(0.35, 1.0, d)) * 0.42; }"
		_shmat = ShaderMaterial.new()
		_shmat.shader = sh
	return _shmat

func _cyl(t: float, b: float, h: float) -> CylinderMesh:
	var c := CylinderMesh.new()
	c.top_radius = t
	c.bottom_radius = b
	c.height = h
	c.radial_segments = 16
	return c

func _add_collar(m: Mob) -> void:
	var t := TorusMesh.new()
	var st: Array = STATS[m.type]
	t.inner_radius = 0.1 + st[0] * 0.2
	t.outer_radius = t.inner_radius + 0.04
	var mat := StandardMaterial3D.new()
	mat.albedo_color = Color(0.85, 0.15, 0.2)
	var y: float = st[1] * 0.75
	var z: float = -st[0] * 0.9
	_mi(m.node, t, mat, Vector3(0, y, z), Vector3.ONE, Vector3(PI / 2 - 0.3, 0, 0))

# ---------------------------------------------------------------- save

func to_data() -> Array:
	var out := []
	for m in mobs:
		if m.tamed:
			out.append({"t": m.type, "p": [m.pos.x, m.pos.y, m.pos.z], "s": m.sitting, "n": m.pet_name, "hp": m.hp})
	return out

func from_data(arr: Array) -> void:
	for d in arr:
		var m := spawn(int(d.t), Vector3(d.p[0], d.p[1] + 0.5, d.p[2]))
		m.tamed = true
		m.sitting = d.s
		m.pet_name = d.n
		m.hp = d.hp
		_add_collar(m)
