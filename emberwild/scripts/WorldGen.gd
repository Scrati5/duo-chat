class_name WorldGen
extends RefCounted
## Deterministic terrain generator. One instance per worker task (cheap to create).

const CS := 16
const H := 128
const SEA := 40

enum { OCEAN, BEACH, MEADOW, FOREST, TAIGA, TUNDRA, DESERT, RUST, MARSH, PEAKS, FROZEN_OCEAN, REEF, KELP_FOREST }
const BIOME_NAMES := ["Open Sea", "Shoreline", "Windmeadow", "Ashwood Forest", "Fir Taiga", "Frostplain",
	"Sunscald Desert", "Rustlands", "Mirefen", "Skyridge Peaks", "Frozen Sea", "Coral Reef", "Kelp Forest"]

var seed_val: int
var n_cont := FastNoiseLite.new()
var n_temp := FastNoiseLite.new()
var n_moist := FastNoiseLite.new()
var n_mount := FastNoiseLite.new()
var n_detail := FastNoiseLite.new()
var n_cave1 := FastNoiseLite.new()
var n_cave2 := FastNoiseLite.new()

func _init(s: int) -> void:
	seed_val = s
	Blocks.init()
	_setup(n_cont, s, 0.0012, 4, FastNoiseLite.FRACTAL_FBM)
	_setup(n_temp, s + 11, 0.0011, 2, FastNoiseLite.FRACTAL_FBM)
	_setup(n_moist, s + 23, 0.0013, 2, FastNoiseLite.FRACTAL_FBM)
	_setup(n_mount, s + 37, 0.0021, 3, FastNoiseLite.FRACTAL_RIDGED)
	_setup(n_detail, s + 41, 0.018, 3, FastNoiseLite.FRACTAL_FBM)
	_setup(n_cave1, s + 53, 0.035, 1, FastNoiseLite.FRACTAL_NONE)
	_setup(n_cave2, s + 67, 0.035, 1, FastNoiseLite.FRACTAL_NONE)

func _setup(n: FastNoiseLite, s: int, f: float, oct: int, ft: int) -> void:
	n.seed = s
	n.noise_type = FastNoiseLite.TYPE_SIMPLEX_SMOOTH
	n.frequency = f
	n.fractal_type = ft
	n.fractal_octaves = oct

static func hash3(x: int, y: int, z: int, s: int) -> float:
	var n: int = x * 374761393 + y * 668265263 + z * 1274126177 + s * 1442695041
	n = (n ^ (n >> 13)) * 1274126177
	n = n ^ (n >> 16)
	return float(n & 0xFFFFFF) / 16777216.0

## Returns [height, biome]
func column(wx: int, wz: int) -> Vector2i:
	var fx := float(wx)
	var fz := float(wz)
	var cont := n_cont.get_noise_2d(fx, fz) * 1.4
	var temp := n_temp.get_noise_2d(fx, fz) * 1.6
	var moist := n_moist.get_noise_2d(fx, fz) * 1.6
	var detail := n_detail.get_noise_2d(fx, fz)
	var mount := n_mount.get_noise_2d(fx, fz) * 0.5 + 0.5
	var h := SEA + 5.0 + cont * 18.0 + detail * 4.0
	if cont < -0.2:
		h = SEA + 1.0 + (cont + 0.2) * 45.0 + detail * 3.0
	var peakw := clampf((cont + 0.05) / 0.55, 0.0, 1.0)
	h += peakw * peakw * pow(mount, 2.2) * 58.0
	var biome := _pick(temp, moist)
	if biome == MARSH:
		var w := clampf((moist - 0.2) * 3.0, 0.0, 0.85)
		h = lerpf(h, SEA + 0.6 + detail * 2.0, w)
	if biome == DESERT:
		h += absf(n_detail.get_noise_2d(fx * 0.4 + 400.0, fz * 0.4)) * 6.0
	# Surface biome is sampled at a warped, dithered position: borders become wavy, with a mixed band of
	# scattered patches several blocks wide instead of a straight hard line.
	var wx2 := fx + n_detail.get_noise_2d(fx * 0.25 + 300.0, fz * 0.25) * 40.0 + n_detail.get_noise_2d(fx * 1.6 + 900.0, fz * 1.6) * 10.0 + (hash3(wx, 7, wz, 13) - 0.5) * 12.0
	var wz2 := fz + n_detail.get_noise_2d(fx * 0.25, fz * 0.25 + 700.0) * 40.0 + n_detail.get_noise_2d(fx * 1.6, fz * 1.6 + 500.0) * 10.0 + (hash3(wx, 9, wz, 17) - 0.5) * 12.0
	biome = _pick(n_temp.get_noise_2d(wx2, wz2) * 1.6, n_moist.get_noise_2d(wx2, wz2) * 1.6)
	# Sea floor: rolling dunes, trenches and seamounts that can rise close to the surface.
	var ow := clampf((-0.2 - cont) * 3.0, 0.0, 1.0)
	if ow > 0.0:
		var sm := n_mount.get_noise_2d(fx * 1.6 + 500.0, fz * 1.6 - 300.0) * 0.5 + 0.5
		h += pow(sm, 3.0) * 38.0 * ow
		h += n_detail.get_noise_2d(fx * 0.35 + 77.0, fz * 0.35) * 5.0 * ow
	var hi := int(h)
	if hi > SEA + 34 and peakw > 0.3:
		biome = PEAKS
	elif hi < SEA:
		if temp < -0.4:
			biome = FROZEN_OCEAN
		elif temp > 0.12 and hi >= SEA - 16:
			biome = REEF
		elif temp < 0.1 and hi <= SEA - 6 and hi >= SEA - 28:
			biome = KELP_FOREST
		else:
			biome = OCEAN
	elif hi <= SEA + 1 and biome != MARSH and temp > -0.4:
		biome = BEACH
	return Vector2i(clampi(hi, 4, H - 12), biome)

static func _pick(temp: float, moist: float) -> int:
	if temp < -0.35:
		return TAIGA if moist > -0.05 else TUNDRA
	if temp > 0.35:
		if moist < -0.15: return DESERT
		if moist < 0.2: return RUST
		return MARSH
	if moist > 0.5: return MARSH
	if moist > 0.05: return FOREST
	return MEADOW

func generate(cx: int, cz: int) -> Dictionary:
	var data := PackedByteArray()
	data.resize(CS * CS * H)
	var ox := cx * CS
	var oz := cz * CS
	# Column info with a 3-block margin for trees.
	const M := 3
	const W := CS + M * 2
	var heights := PackedInt32Array(); heights.resize(W * W)
	var biomes := PackedByteArray(); biomes.resize(W * W)
	for ix in W:
		for iz in W:
			var c := column(ox + ix - M, oz + iz - M)
			heights[ix * W + iz] = c.x
			biomes[ix * W + iz] = c.y
	var maxy := 0
	for x in CS:
		for z in CS:
			var ci := (x + M) * W + (z + M)
			var h := heights[ci]
			var biome := biomes[ci]
			var wx := ox + x
			var wz := oz + z
			var base := (x * CS + z) * H
			var top := Blocks.GRASS
			var fill := Blocks.DIRT
			var depth := 3
			match biome:
				OCEAN, FROZEN_OCEAN:
					var r := hash3(wx, 0, wz, 5)
					top = Blocks.SAND if h > SEA - 6 else (Blocks.CLAY if r < 0.3 else Blocks.GRAVEL)
					fill = Blocks.SAND
					if h < SEA - 20:
						top = Blocks.SEASTONE if r < 0.65 else Blocks.GRAVEL
						fill = Blocks.SEASTONE
				REEF:
					var rn := n_detail.get_noise_2d(wx * 2.0 + 40.0, wz * 2.0)
					top = _coral(wx, wz) if rn > -0.15 else Blocks.SAND
					fill = Blocks.SAND
				KELP_FOREST:
					top = Blocks.GRAVEL if hash3(wx, 0, wz, 6) < 0.4 else Blocks.SAND
					fill = Blocks.SAND
				BEACH:
					top = Blocks.SAND; fill = Blocks.SAND; depth = 4
				DESERT:
					top = Blocks.SAND; fill = Blocks.SAND; depth = 5
				RUST:
					top = Blocks.RUST_SAND; fill = Blocks.OCHRE; depth = 6
				TUNDRA:
					top = Blocks.SNOW
				TAIGA:
					top = Blocks.SNOW if h > SEA + 14 else Blocks.GRASS
				MARSH:
					top = Blocks.MUD if hash3(wx, 1, wz, 9) < 0.35 else Blocks.GRASS
					fill = Blocks.MUD
				PEAKS:
					top = Blocks.SNOW if h > SEA + 46 else Blocks.STONE
					fill = Blocks.STONE
			data[base] = Blocks.DEEPSTONE
			var sea := biome == OCEAN or biome == FROZEN_OCEAN or biome == REEF or biome == KELP_FOREST
			for y in range(1, h + 1):
				if sea and y > 3 and y > h - 16:
					# Flooded sea caves and grottos that open onto the sea floor.
					var s1 := n_cave1.get_noise_3d(wx * 0.8, y * 1.3, wz * 0.8)
					if absf(s1) < 0.13:
						var s2 := n_cave2.get_noise_3d(wx * 0.8, y * 1.3, wz * 0.8)
						if absf(s2) < 0.16:
							var under := data[base + y - 1]
							if Blocks.SOLID[under] == 1 and under != Blocks.CHEST and hash3(wx, y, wz, 47) < 0.004:
								data[base + y] = Blocks.CHEST
							elif Blocks.SOLID[under] == 1 and hash3(wx, y, wz, 48) < 0.01:
								data[base + y] = Blocks.GLOWSHELL
							else:
								data[base + y] = Blocks.WATER
							continue
				var id := Blocks.STONE
				if y == h:
					id = top
				elif y > h - depth:
					id = fill
					if biome == RUST and (y % 3) == 0:
						id = Blocks.RUST_SAND
					elif biome == DESERT and y < h - 3:
						id = Blocks.SANDSTONE
				else:
					if y < h - 5 and y > 2:
						var c1 := n_cave1.get_noise_3d(wx, y * 1.6, wz)
						if absf(c1) < 0.09:
							var c2 := n_cave2.get_noise_3d(wx, y * 1.6, wz)
							if absf(c2) < 0.09:
								continue
					id = _ore(wx, y, wz)
				data[base + y] = id
			if h < SEA:
				for y in range(h + 1, SEA + 1):
					data[base + y] = Blocks.WATER
				if biome == FROZEN_OCEAN:
					data[base + SEA] = Blocks.ICE
				_sea_life(data, base, h, biome, wx, wz)
			elif biome == MARSH and h == SEA and hash3(wx, 3, wz, 2) < 0.4:
				data[base + h] = Blocks.WATER
			else:
				_plant(data, base, h, top, biome, wx, wz)
			maxy = maxi(maxy, maxi(h, SEA) + 1)
	# Trees (including ones rooted in neighbouring columns that overhang this chunk).
	for ix in W:
		for iz in W:
			var ci := ix * W + iz
			var h := heights[ci]
			if h <= SEA:
				continue
			var biome := biomes[ci]
			var wx := ox + ix - M
			var wz := oz + iz - M
			var r := hash3(wx, 7, wz, 77)
			var dens := 0.0
			match biome:
				FOREST: dens = 0.045
				MEADOW: dens = 0.004
				TAIGA: dens = 0.035
				MARSH: dens = 0.012
				DESERT: dens = 0.006
				TUNDRA: dens = 0.002
				RUST: dens = 0.004
			var shrub := false
			if r >= dens:
				# Low leafy shrubs between the trees.
				if (biome == FOREST or biome == MEADOW or biome == MARSH) and r < dens + (0.012 if biome == FOREST else 0.004):
					shrub = true
				else:
					continue
			var lx := ix - M
			var lz := iz - M
			var r2 := hash3(wx, 8, wz, 78)
			var top_ok := true
			if lx >= 0 and lx < CS and lz >= 0 and lz < CS:
				var tb := data[(lx * CS + lz) * H + h]
				top_ok = tb == Blocks.GRASS or tb == Blocks.SNOW or tb == Blocks.SAND or tb == Blocks.MUD or tb == Blocks.RUST_SAND
			if not top_ok:
				continue
			var th := 0
			if shrub:
				var lid := Blocks.LEAVES_PALE if biome == MEADOW else Blocks.LEAVES_ASH
				for dx in range(-1, 2):
					for dz in range(-1, 2):
						if (dx == 0 and dz == 0) or hash3(wx + dx, h, wz + dz, 88) < 0.55:
							_put(data, lx + dx, h + 1, lz + dz, lid, false)
				if r2 < 0.5:
					_put(data, lx, h + 2, lz, lid, false)
				maxy = maxi(maxy, h + 3)
				continue
			match biome:
				FOREST, MEADOW, MARSH:
					if r2 < 0.3 and biome == FOREST:
						th = _tree_pale(data, lx, h + 1, lz, r2)
					else:
						th = _tree_ash(data, lx, h + 1, lz, r2)
				TAIGA, TUNDRA:
					th = _tree_fir(data, lx, h + 1, lz, r2)
				RUST:
					th = _tree_umbrella(data, lx, h + 1, lz, r2)
				DESERT:
					var ch := 2 + int(r2 * 3.0)
					for y in ch:
						_put(data, lx, h + 1 + y, lz, Blocks.CACTUS, true)
					th = ch
			maxy = maxi(maxy, h + th + 2)
	return {"data": data, "maxy": mini(maxy, H - 1)}

func _coral(wx: int, wz: int) -> int:
	var c := hash3(wx >> 2, 1, wz >> 2, 62)
	if hash3(wx, 1, wz, 63) < 0.2:
		c = hash3(wx, 2, wz, 64)
	return Blocks.CORAL_RED if c < 0.34 else (Blocks.CORAL_BLUE if c < 0.67 else Blocks.CORAL_GOLD)

## Plants, coral heads, glowing shells and the odd sunken chest on the sea floor.
func _sea_life(data: PackedByteArray, base: int, h: int, biome: int, wx: int, wz: int) -> void:
	var floor_b := data[base + h]
	if floor_b == Blocks.WATER or floor_b == Blocks.CHEST:
		return
	var room := SEA - 1 - h
	if room < 1:
		return
	var r := hash3(wx, 4, wz, 41)
	var chest_p := 0.004 if biome == REEF else 0.0014
	if hash3(wx, 5, wz, 43) < chest_p:
		data[base + h + 1] = Blocks.CHEST
		return
	match biome:
		REEF:
			var n := n_detail.get_noise_2d(wx * 3.0, wz * 3.0 + 90.0)
			if Blocks.is_coral(floor_b) and n > 0.12:
				var tall := mini(1 + int((n - 0.12) * 9.0), room - 1)
				var cb := _coral(wx + 7, wz)
				for y in tall:
					data[base + h + 1 + y] = cb
				if tall + 1 <= room and r < 0.5:
					data[base + h + 1 + tall] = Blocks.SEA_FAN
			elif r < 0.3:
				data[base + h + 1] = Blocks.SEA_FAN
			elif r < 0.55:
				data[base + h + 1] = Blocks.SEAGRASS
			elif r < 0.565:
				data[base + h] = Blocks.GLOWSHELL
		KELP_FOREST:
			if r < 0.2:
				var kh := maxi(1, int(room * (0.35 + 0.65 * hash3(wx, 6, wz, 44))))
				for y in kh:
					data[base + h + 1 + y] = Blocks.KELP
			elif r < 0.45:
				data[base + h + 1] = Blocks.SEAGRASS
		OCEAN:
			if r < 0.2:
				data[base + h + 1] = Blocks.SEAGRASS
			elif r < 0.215:
				var kh := mini(room, 2 + int(hash3(wx, 6, wz, 44) * 5.0))
				for y in kh:
					data[base + h + 1 + y] = Blocks.KELP
			elif r < 0.222:
				data[base + h] = Blocks.GLOWSHELL
		FROZEN_OCEAN:
			if r < 0.06 and room > 1:
				data[base + h + 1] = Blocks.SEAGRASS

func _ore(wx: int, y: int, wz: int) -> int:
	var cell := hash3(wx >> 1, y >> 1, wz >> 1, 101)
	if cell < 0.05:
		var b := hash3(wx, y, wz, 102)
		if b < 0.6:
			if y < 20 and cell < 0.004: return Blocks.GLIMMER_ORE
			if y < 52 and cell < 0.016: return Blocks.IRON_ORE
			if y < 80 and cell < 0.05 and cell > 0.02: return Blocks.COAL_ORE
	if y > 30 and hash3(wx, y, wz, 103) < 0.004:
		return Blocks.GRAVEL
	return Blocks.STONE

func _plant(data: PackedByteArray, base: int, h: int, top: int, biome: int, wx: int, wz: int) -> void:
	if h + 1 >= H:
		return
	var r := hash3(wx, 2, wz, 31)
	var id := Blocks.AIR
	match biome:
		MEADOW:
			if r < 0.45: id = Blocks.TALL_GRASS
			elif r < 0.48: id = Blocks.FLOWER_GOLD
			elif r < 0.5: id = Blocks.FLOWER_RED
			elif r < 0.505: id = Blocks.BERRY_BUSH
			elif r < 0.52: id = Blocks.BLUEBELL
			elif r < 0.523: id = Blocks.MUSHROOM
		FOREST:
			if r < 0.3: id = Blocks.TALL_GRASS
			elif r < 0.315: id = Blocks.BERRY_BUSH
			elif r < 0.33: id = Blocks.FLOWER_RED
			elif r < 0.44: id = Blocks.FERN
			elif r < 0.46: id = Blocks.MUSHROOM
			elif r < 0.475: id = Blocks.BLUEBELL
		TAIGA:
			if top == Blocks.GRASS and r < 0.2: id = Blocks.TALL_GRASS
			elif r < 0.08: id = Blocks.BERRY_BUSH
			elif top == Blocks.GRASS and r < 0.3: id = Blocks.FERN
			elif r < 0.31: id = Blocks.MUSHROOM
			elif top == Blocks.SNOW and r < 0.36: id = Blocks.HEATHER
		TUNDRA:
			if r < 0.05: id = Blocks.HEATHER
		MARSH:
			if r < 0.3 and top == Blocks.GRASS: id = Blocks.TALL_GRASS
			elif r < 0.45: id = Blocks.REED
			elif r < 0.47: id = Blocks.MUSHROOM
		BEACH:
			if r < 0.03: id = Blocks.REED
		DESERT, RUST:
			if r < 0.02: id = Blocks.DRY_BUSH
		PEAKS:
			if top == Blocks.STONE and r < 0.03: data[base + h] = Blocks.GRAVEL
			elif top == Blocks.SNOW and r < 0.02: id = Blocks.HEATHER
	if id != Blocks.AIR:
		data[base + h + 1] = id

func _put(data: PackedByteArray, x: int, y: int, z: int, id: int, force: bool) -> void:
	if x < 0 or x >= CS or z < 0 or z >= CS or y <= 0 or y >= H:
		return
	var i := (x * CS + z) * H + y
	var cur := data[i]
	if force or cur == Blocks.AIR or Blocks.RENDER[cur] == Blocks.R_CROSS:
		data[i] = id

func _tree_ash(data: PackedByteArray, x: int, y: int, z: int, r: float) -> int:
	var th := 4 + int(r * 3.0)
	var rad := 2.6
	var cy := y + th
	for dx in range(-3, 4):
		for dz in range(-3, 4):
			for dy in range(-2, 3):
				var d := Vector3(dx, dy * 1.3, dz).length()
				if d <= rad and hash3(x + dx, cy + dy, z + dz, 5) > (d - 1.8) * 0.8:
					_put(data, x + dx, cy + dy, z + dz, Blocks.LEAVES_ASH, false)
	for i in th + 1:
		_put(data, x, y + i, z, Blocks.LOG_ASH, true)
	return th + 3

func _tree_pale(data: PackedByteArray, x: int, y: int, z: int, r: float) -> int:
	var th := 6 + int(r * 6.0)
	for dy in range(-3, 3):
		var rad := 1.8 if dy > -3 and dy < 2 else 1.0
		for dx in range(-2, 3):
			for dz in range(-2, 3):
				if Vector2(dx, dz).length() <= rad:
					_put(data, x + dx, y + th + dy, z + dz, Blocks.LEAVES_PALE, false)
	for i in th + 1:
		_put(data, x, y + i, z, Blocks.LOG_PALE, true)
	return th + 3

## Flat-topped savanna tree with a leaning trunk and a wide thin canopy.
func _tree_umbrella(data: PackedByteArray, x: int, y: int, z: int, r: float) -> int:
	var th := 5 + int(r * 3.0)
	var lean := Vector2i(1 if r > 0.5 else -1, 0) if fmod(r * 13.0, 1.0) < 0.5 else Vector2i(0, 1 if r > 0.5 else -1)
	var tx := x
	var tz := z
	for i in th:
		if i == th / 2:
			tx += lean.x
			tz += lean.y
		_put(data, tx, y + i, tz, Blocks.LOG_ASH, true)
	var cy := y + th
	for dx in range(-3, 4):
		for dz in range(-3, 4):
			var d := Vector2(dx, dz).length()
			if d <= 3.2 and hash3(tx + dx, cy, tz + dz, 9) > (d - 2.4) * 0.9:
				_put(data, tx + dx, cy, tz + dz, Blocks.LEAVES_ASH, false)
			if d <= 1.8:
				_put(data, tx + dx, cy + 1, tz + dz, Blocks.LEAVES_ASH, false)
	_put(data, tx, cy, tz, Blocks.LOG_ASH, true)
	return th + 2

func _tree_fir(data: PackedByteArray, x: int, y: int, z: int, r: float) -> int:
	var th := 7 + int(r * 5.0)
	var layers := th - 2
	for i in layers:
		var yy := y + 2 + i
		var rad := (1.0 - float(i) / layers) * 3.0 + (0.6 if i % 2 == 0 else 0.0)
		for dx in range(-3, 4):
			for dz in range(-3, 4):
				if Vector2(dx, dz).length() <= rad:
					_put(data, x + dx, yy, z + dz, Blocks.LEAVES_FIR, false)
	_put(data, x, y + th, z, Blocks.LEAVES_FIR, false)
	_put(data, x, y + th + 1, z, Blocks.LEAVES_FIR, false)
	for i in th:
		_put(data, x, y + i, z, Blocks.LOG_FIR, true)
	return th + 2
