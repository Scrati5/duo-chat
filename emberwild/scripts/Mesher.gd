class_name Mesher
## Builds chunk mesh arrays from a padded voxel copy. Runs on worker threads.
## Natural terrain is smoothed: exposed upper lattice corners are lowered into slopes and given
## density-gradient normals, so hills read as rolling ground instead of stairs. Collision stays blocky.

const CS := 16
const H := 128
const PH := H + 2
const PW := CS + 2
const SX := PW * PH
const AO_CURVE := [0.5, 0.68, 0.85, 1.0]
const SLOPE := 0.24

static var OFF := PackedInt32Array()
static var NORM: Array[Vector3] = []
static var CORN: Array = []        # [dir][corner] -> Vector3 (0/1 lattice offsets)
static var AOFF := PackedInt32Array()  # (dir*4 + corner)*3 + k
static var LOFF := PackedInt32Array()  # (dir*4 + corner) -> index offset of the lattice point's (-,-,-) cell
static var UVS: Array = []
static var CELL8 := PackedInt32Array()
static var CELLV: Array[Vector3] = []
static var _ready := false

static func init() -> void:
	if _ready:
		return
	_ready = true
	Blocks.init()
	OFF = PackedInt32Array([SX, -SX, 1, -1, PH, -PH])
	var normals := [Vector3(1,0,0), Vector3(-1,0,0), Vector3(0,1,0), Vector3(0,-1,0), Vector3(0,0,1), Vector3(0,0,-1)]
	var tu := [Vector3(0,1,0), Vector3(0,0,1), Vector3(0,0,1), Vector3(1,0,0), Vector3(1,0,0), Vector3(0,1,0)]
	var tv := [Vector3(0,0,1), Vector3(0,1,0), Vector3(1,0,0), Vector3(0,0,1), Vector3(0,1,0), Vector3(1,0,0)]
	AOFF.resize(6 * 4 * 3)
	LOFF.resize(6 * 4)
	for d in 6:
		NORM.append(normals[d])
		var corners := []
		var uvs := []
		for c in 4:
			var su := 1 if (c == 1 or c == 2) else 0
			var sv := 1 if (c == 2 or c == 3) else 0
			var u: Vector3 = tu[d]
			var v: Vector3 = tv[d]
			var n: Vector3 = normals[d]
			var pp := Vector3(0.5, 0.5, 0.5) + n * 0.5 + u * (su - 0.5) + v * (sv - 0.5)
			pp = pp.round()
			corners.append(pp)
			if d < 2:
				uvs.append(Vector2(pp.z, 1.0 - pp.y))
			elif d < 4:
				uvs.append(Vector2(pp.x, pp.z))
			else:
				uvs.append(Vector2(pp.x, 1.0 - pp.y))
			var ou := _idx_off(u) * (su * 2 - 1)
			var ov := _idx_off(v) * (sv * 2 - 1)
			AOFF[(d * 4 + c) * 3] = ou
			AOFF[(d * 4 + c) * 3 + 1] = ov
			AOFF[(d * 4 + c) * 3 + 2] = ou + ov
			LOFF[d * 4 + c] = (int(pp.x) - 1) * SX + (int(pp.y) - 1) + (int(pp.z) - 1) * PH
		CORN.append(corners)
		UVS.append(uvs)
	# The 8 cells around a lattice point, relative to its (-,-,-) cell; first 4 are the lower layer.
	for dy in 2:
		for dx in 2:
			for dz in 2:
				CELL8.append(dx * SX + dy + dz * PH)
				CELLV.append(Vector3(dx - 0.5, dy - 0.5, dz - 0.5))

static func _idx_off(v: Vector3) -> int:
	return int(v.x) * SX + int(v.y) + int(v.z) * PH

## chunks: 9 PackedByteArrays, index (dx+1)*3 + (dz+1)
static func build_padded(chunks: Array) -> PackedByteArray:
	var p := PackedByteArray()
	for px in PW:
		var cxo := 0 if px == 0 else (2 if px == PW - 1 else 1)
		var lx := (px - 1) & 15
		for pz in PW:
			var czo := 0 if pz == 0 else (2 if pz == PW - 1 else 1)
			var lz := (pz - 1) & 15
			var src: PackedByteArray = chunks[cxo * 3 + czo]
			var a := (lx * CS + lz) * H
			p.append(Blocks.DEEPSTONE)
			p.append_array(src.slice(a, a + H))
			p.append(Blocks.AIR)
	return p

static func _pattern(id: int, d: int) -> int:
	match id:
		Blocks.GRASS: return 1 if d == 2 else (2 if d != 3 else 19)
		Blocks.SNOW: return 14 if d == 2 else (13 if d != 3 else 19)
		Blocks.DIRT, Blocks.MUD, Blocks.CLAY: return 19
		Blocks.LOG_ASH, Blocks.LOG_FIR, Blocks.LOG_PALE: return 3 if d == 2 or d == 3 else 4
		Blocks.PLANKS, Blocks.DARK_PLANKS: return 5
		Blocks.BRICK: return 6
		Blocks.LEAVES_ASH, Blocks.LEAVES_FIR, Blocks.LEAVES_PALE: return 7
		Blocks.WORKBENCH: return 8 if d == 2 else 5
		Blocks.KILN: return 9 if d != 2 and d != 3 else 6
		Blocks.COAL_ORE: return 10
		Blocks.IRON_ORE: return 11
		Blocks.GLIMMER_ORE: return 12
		Blocks.THATCH: return 15
		Blocks.CACTUS: return 16
		Blocks.STONE, Blocks.RUBBLE, Blocks.MOSS_STONE, Blocks.DEEPSTONE, Blocks.OCHRE, Blocks.SANDSTONE: return 17
		Blocks.SAND, Blocks.RUST_SAND: return 18
		Blocks.GRAVEL: return 20
		Blocks.SEASTONE: return 17
		Blocks.CORAL_RED, Blocks.CORAL_BLUE, Blocks.CORAL_GOLD: return 21
		Blocks.GLOWSHELL: return 22
		Blocks.CHEST: return 23
	return 0

static func build(p: PackedByteArray, maxy: int, ox: int, oz: int) -> Dictionary:
	init()
	var S := [_surf(), _surf(), _surf(), _surf()]  # 0 opaque, 1 cutout (leaves/glass), 2 water, 3 plants (no shadows)
	var opaque := Blocks.OPAQUE
	var render := Blocks.RENDER
	var natural := Blocks.NATURAL
	var hm := PackedInt32Array(); hm.resize(PW * PW)
	for col in PW * PW:
		var base := col * PH
		var y := PH - 2
		while y > 0:
			if opaque[p[base + y]] == 1:
				break
			y -= 1
		hm[col] = y
	var ytop := mini(maxy + 1, H - 1)
	for x in CS:
		for z in CS:
			var colbase := ((x + 1) * PW + (z + 1)) * PH
			for y in range(0, ytop + 1):
				var i := colbase + y + 1
				var b := p[i]
				if b == Blocks.AIR:
					continue
				var rt := render[b]
				if rt == Blocks.R_CUBE:
					if Blocks.is_log(b):
						_log(S[0], p, hm, b, i, Vector3(x, y, z))
						continue
					var leaves := Blocks.is_leaves(b)
					var target: Dictionary = S[1] if leaves or opaque[b] == 0 else S[0]
					var nat := natural[b] == 1
					var jitter := 1.0 if nat else 0.95 + 0.1 * WorldGen.hash3(ox + x, y, oz + z, 3)
					for d in 6:
						var n := i + OFF[d]
						var nb := p[n]
						if opaque[nb] == 1 or nb == b:
							continue
						if leaves:
							_leaf_face(target, p, hm, b, d, n, Vector3(x, y, z), WorldGen.hash3(ox + x, y * 7 + d, oz + z, 4))
						else:
							_face(target, p, hm, b, d, i, n, Vector3(x, y, z), jitter, 1.0, nat)
				elif rt == Blocks.R_WATER:
					var above := p[i + 1]
					var top_h := 1.0 if (above == Blocks.WATER or Blocks.WET[above] == 1) else 0.88
					for d in 6:
						var n := i + OFF[d]
						var nb := p[n]
						if nb == Blocks.WATER or opaque[nb] == 1 or nb == Blocks.ICE or d == 3 or Blocks.WET[nb] == 1:
							continue
						_face(S[2], p, hm, b, d, i, n, Vector3(x, y, z), 1.0, top_h, false)
				elif rt == Blocks.R_CROSS:
					var drop := 0.0
					if natural[p[i - 1]] == 1:
						for c in 4:
							drop += _lattice(p, i - 1 + LOFF[2 * 4 + c]).w
						drop *= 0.25
					_cross(S[3], p, hm, b, i, Vector3(x, y + drop, z), WorldGen.hash3(ox + x, y, oz + z, 9))
				elif rt == Blocks.R_TORCH:
					var sky := _sky(hm, i)
					if b == Blocks.TORCH:
						var c := Blocks.C_SIDE[b]
						_box(S[0], Vector3(x + 0.45, y, z + 0.45), Vector3(x + 0.55, y + 0.55, z + 0.55), c, 4, 0.0, sky)
						_box(S[0], Vector3(x + 0.43, y + 0.55, z + 0.43), Vector3(x + 0.57, y + 0.66, z + 0.57), Blocks.C_TOP[b], 0, 1.0, 1.0)
					else:
						var lc := Blocks.C_SIDE[b]
						_box(S[0], Vector3(x + 0.08, y, z + 0.38), Vector3(x + 0.92, y + 0.2, z + 0.62), lc, 4, 0.0, sky)
						_box(S[0], Vector3(x + 0.38, y + 0.18, z + 0.08), Vector3(x + 0.62, y + 0.36, z + 0.92), lc, 4, 0.0, sky)
						_box(S[0], Vector3(x + 0.3, y, z + 0.3), Vector3(x + 0.7, y + 0.12, z + 0.7), Color(1.0, 0.45, 0.12), 0, 1.0, 1.0)
	var out := {}
	for s in 4:
		var sd: Dictionary = S[s]
		if sd.v.size() > 0:
			var arr := []
			arr.resize(Mesh.ARRAY_MAX)
			arr[Mesh.ARRAY_VERTEX] = sd.v
			arr[Mesh.ARRAY_NORMAL] = sd.n
			arr[Mesh.ARRAY_COLOR] = sd.c
			arr[Mesh.ARRAY_TEX_UV] = sd.uv
			arr[Mesh.ARRAY_TEX_UV2] = sd.uv2
			arr[Mesh.ARRAY_INDEX] = sd.i
			out[s] = arr
	return out

static func _surf() -> Dictionary:
	return {"v": PackedVector3Array(), "n": PackedVector3Array(), "c": PackedColorArray(),
		"uv": PackedVector2Array(), "uv2": PackedVector2Array(), "i": PackedInt32Array()}

static func _sky(hm: PackedInt32Array, n: int) -> float:
	var col := n / PH
	var py := n - col * PH
	var top := hm[col]
	if py > top:
		return 1.0
	return clampf(1.0 - float(top - py) * 0.09, 0.2, 0.85)

## Lattice point analysis. b0 = padded index of the (-,-,-) cell around the point.
## Returns (normal.x, normal.y, normal.z, vertical offset). Offset is 0 when built blocks touch the point.
static func _lattice(p: PackedByteArray, b0: int) -> Vector4:
	var opaque := Blocks.OPAQUE
	var natural := Blocks.NATURAL
	var g := Vector3.ZERO
	var low := 0
	var up := 0
	var built := false
	for k in 8:
		var b := p[b0 + CELL8[k]]
		if opaque[b] == 1:
			if natural[b] == 0:
				built = true
			if k < 4: low += 1
			else: up += 1
		else:
			g += CELLV[k]
	var dy := 0.0
	if up == 0 and low > 0 and low < 4 and not built:
		dy = -float(4 - low) * SLOPE
	return Vector4(g.x, g.y, g.z, dy)

static func _face(s: Dictionary, p: PackedByteArray, hm: PackedInt32Array, b: int, d: int, i: int, n: int,
		pos: Vector3, jitter: float, top_h: float, nat: bool) -> void:
	var opaque := Blocks.OPAQUE
	var col: Color
	if d == 2: col = Blocks.C_TOP[b]
	elif d == 3: col = Blocks.C_BOT[b]
	else: col = Blocks.C_SIDE[b]
	col = Color(col.r * jitter, col.g * jitter, col.b * jitter, 1.0)
	var sky := _sky(hm, n)
	var pat := float(_pattern(b, d))
	var emit := Blocks.EMIT[b]
	var start: int = s.v.size()
	var aos := [0, 0, 0, 0]
	var corners: Array = CORN[d]
	var uvs: Array = UVS[d]
	var nrm := NORM[d]
	for c in 4:
		var k := (d * 4 + c) * 3
		var s1 := opaque[p[n + AOFF[k]]]
		var s2 := opaque[p[n + AOFF[k + 1]]]
		var cc := opaque[p[n + AOFF[k + 2]]]
		var ao := 0 if (s1 == 1 and s2 == 1) else 3 - (s1 + s2 + cc)
		aos[c] = ao
		var cp: Vector3 = corners[c]
		var vn := nrm
		if nat:
			var L := _lattice(p, i + LOFF[d * 4 + c])
			cp.y += L.w
			var g := Vector3(L.x, L.y, L.z)
			if g.length_squared() > 0.01:
				vn = (g.normalized() * 0.75 + nrm * 0.25).normalized()
		elif top_h < 1.0 and cp.y > 0.5:
			cp.y = top_h
		s.v.append(pos + cp)
		s.n.append(vn)
		var vcol := col
		var e2 := emit
		if nat and d == 2 and emit == 0.0:
			# Blend biome surfaces: per-corner turf weight + averaged colour of the neighbouring non-turf ground.
			var bl := _corner_blend(p, i, int(corners[c].x), int(corners[c].z), b)
			e2 = bl.a
			if bl.a < 0.999 or b == Blocks.GRASS:
				vcol = Color(bl.r * jitter, bl.g * jitter, bl.b * jitter)
		vcol.a = AO_CURVE[ao] * sky
		s.c.append(vcol)
		s.uv.append(uvs[c])
		s.uv2.append(Vector2(pat, e2))
	if aos[0] + aos[2] >= aos[1] + aos[3]:
		s.i.append_array([start, start + 2, start + 1, start, start + 3, start + 2])
	else:
		s.i.append_array([start + 1, start + 3, start + 2, start + 1, start, start + 3])

static var _DIRT_C := Color.html("#80603f")

## For a top-face corner: rgb = average top colour of the non-turf ground around it (dirt if all turf),
## a = fraction of the four surrounding surface columns that are turf.
static func _corner_blend(p: PackedByteArray, i: int, cx: int, cz: int, self_b: int) -> Color:
	var g := 0.0
	var cnt := 0.0
	var acc := Color(0, 0, 0)
	var other := 0.0
	for dx in [cx - 1, cx]:
		for dz in [cz - 1, cz]:
			var j: int = i + dx * SX + dz * PH
			var t := p[j]
			if Blocks.NATURAL[t] != 1:
				var below := p[j - 1]
				var above := p[j + 1]
				if Blocks.NATURAL[below] == 1:
					t = below
				elif Blocks.NATURAL[above] == 1:
					t = above
				else:
					continue
			elif Blocks.NATURAL[p[j + 1]] == 1:
				t = p[j + 1]
			cnt += 1.0
			if t == Blocks.GRASS:
				g += 1.0
			else:
				acc += Blocks.C_TOP[t]
				other += 1.0
	if cnt == 0.0:
		var own := Blocks.C_TOP[self_b] if self_b != Blocks.GRASS else _DIRT_C
		return Color(own.r, own.g, own.b, 1.0 if self_b == Blocks.GRASS else 0.0)
	var c := _DIRT_C if other == 0.0 else Color(acc.r / other, acc.g / other, acc.b / other)
	return Color(c.r, c.g, c.b, g / cnt)

## Puffy, jittered canopy face (alpha-cut leaf clusters in the shader).
static func _leaf_face(s: Dictionary, p: PackedByteArray, hm: PackedInt32Array, b: int, d: int, n: int, pos: Vector3, r: float) -> void:
	var col := Blocks.C_SIDE[b]
	var sky := maxf(_sky(hm, n), 0.55)
	col.a = sky * (0.85 + 0.15 * r)
	var start: int = s.v.size()
	var corners: Array = CORN[d]
	var uvs: Array = UVS[d]
	var nrm := NORM[d]
	for c in 4:
		var cp: Vector3 = corners[c]
		var out := (cp - Vector3(0.5, 0.5, 0.5))
		var j := WorldGen.hash3(int(pos.x * 2.0 + cp.x * 2.0), int(pos.y * 2.0 + cp.y * 2.0), int(pos.z * 2.0 + cp.z * 2.0), 6)
		var j2 := WorldGen.hash3(int(pos.x * 3.0 + cp.x * 3.0), int(pos.y * 3.0 + cp.y * 3.0), int(pos.z * 3.0 + cp.z * 3.0), 8)
		var tang := Vector3(j - 0.5, j2 - 0.5, (j + j2) * 0.5 - 0.5) * 0.45
		var v := pos + cp + out * (0.5 + 0.45 * j) + nrm * (0.1 + 0.25 * j2) + tang
		s.v.append(v)
		s.n.append((out.normalized() * 0.6 + nrm * 0.4 + Vector3.UP * 0.3).normalized())
		s.c.append(col)
		s.uv.append(uvs[c])
		s.uv2.append(Vector2(float(b), r))
	s.i.append_array([start, start + 2, start + 1, start, start + 3, start + 2])

## Round-ish trunk: inset octagon-like column with radial normals.
static func _log(s: Dictionary, p: PackedByteArray, hm: PackedInt32Array, b: int, i: int, pos: Vector3) -> void:
	var r := 0.34
	var sky := _sky(hm, i + 1)
	var side := Blocks.C_SIDE[b]
	var top := Blocks.C_TOP[b]
	side.a = sky
	top.a = sky
	var segs := 8
	var below_log := Blocks.is_log(p[i - 1])
	var y0 := 0.0
	if not below_log and Blocks.NATURAL[p[i - 1]] == 1:
		y0 = -0.35   # sink into sloped ground
	for k in segs:
		var a0 := TAU * k / segs
		var a1 := TAU * (k + 1) / segs
		var d0 := Vector3(cos(a0), 0, sin(a0))
		var d1 := Vector3(cos(a1), 0, sin(a1))
		var c := Vector3(0.5, 0, 0.5)
		var start: int = s.v.size()
		var vs := [c + d0 * r + Vector3(0, y0, 0), c + d1 * r + Vector3(0, y0, 0), c + d1 * r + Vector3(0, 1, 0), c + d0 * r + Vector3(0, 1, 0)]
		var ns := [d0, d1, d1, d0]
		var us := [Vector2(float(k) / segs, 1), Vector2(float(k + 1) / segs, 1), Vector2(float(k + 1) / segs, 0), Vector2(float(k) / segs, 0)]
		for q in 4:
			s.v.append(pos + vs[q])
			s.n.append(ns[q])
			s.c.append(side)
			s.uv.append(us[q])
			s.uv2.append(Vector2(4.0, 0.0))
		s.i.append_array([start, start + 1, start + 2, start, start + 2, start + 3])
	if not Blocks.is_log(p[i + 1]) and Blocks.OPAQUE[p[i + 1]] == 0:
		var start: int = s.v.size()
		s.v.append(pos + Vector3(0.5, 1.0, 0.5)); s.n.append(Vector3.UP); s.c.append(top); s.uv.append(Vector2(0.5, 0.5)); s.uv2.append(Vector2(3.0, 0.0))
		for k in segs:
			var a := TAU * k / segs
			s.v.append(pos + Vector3(0.5 + cos(a) * r, 1.0, 0.5 + sin(a) * r))
			s.n.append(Vector3.UP)
			s.c.append(top)
			s.uv.append(Vector2(0.5 + cos(a) * 0.5, 0.5 + sin(a) * 0.5))
			s.uv2.append(Vector2(3.0, 0.0))
		for k in segs:
			s.i.append_array([start, start + 1 + (k + 1) % segs, start + 1 + k])

static func _cross(s: Dictionary, p: PackedByteArray, hm: PackedInt32Array, b: int, i: int, pos: Vector3, r: float) -> void:
	var sky := _sky(hm, i)
	var col := Blocks.C_TOP[b]
	col.a = sky
	var pat := float(b)
	var off := Vector3((r - 0.5) * 0.3, 0, (fmod(r * 7.0, 1.0) - 0.5) * 0.3)
	var hgt := 0.8 + r * 0.5 if b == Blocks.TALL_GRASS else 0.9
	var w := 0.62 if b == Blocks.TALL_GRASS else 0.4
	var quads := 3 if b == Blocks.TALL_GRASS else 2
	if b == Blocks.KELP:
		# Stacked kelp cells line up into one continuous stalk.
		off = Vector3.ZERO
		hgt = 1.0
		w = 0.42
		r = 0.37
	elif b == Blocks.SEAGRASS:
		hgt = 0.9 + r * 0.6
		w = 0.55
		quads = 3
	elif b == Blocks.SEA_FAN:
		hgt = 0.85
		w = 0.45
	elif b == Blocks.REED:
		hgt = 1.3 + r * 0.4
		w = 0.42
		quads = 3
	elif b == Blocks.FERN:
		hgt = 0.7 + r * 0.3
		w = 0.6
		quads = 3
	elif b == Blocks.MUSHROOM:
		hgt = 0.42
		w = 0.26
	elif b == Blocks.HEATHER:
		hgt = 0.5
		w = 0.5
		quads = 3
	for q in quads:
		var ang := r * TAU + PI * q / quads
		var dv := Vector3(cos(ang), 0, sin(ang)) * w
		var a := Vector3(0.5, 0, 0.5) - dv
		var e := Vector3(0.5, 0, 0.5) + dv
		var start: int = s.v.size()
		var lean := Vector3(sin(ang * 3.0), 0, cos(ang * 2.0)) * 0.12
		var vs := [pos + off + a, pos + off + e, pos + off + e + Vector3(0, hgt, 0) + lean, pos + off + a + Vector3(0, hgt, 0) + lean]
		var uvs := [Vector2(0, 1), Vector2(1, 1), Vector2(1, 0), Vector2(0, 0)]
		for c in 4:
			s.v.append(vs[c])
			s.n.append(Vector3.UP)
			s.c.append(col)
			s.uv.append(uvs[c])
			s.uv2.append(Vector2(pat, r))
		s.i.append_array([start, start + 2, start + 1, start, start + 3, start + 2])

static func _box(s: Dictionary, mn: Vector3, mx: Vector3, col: Color, pat: int, emit: float, sky: float) -> void:
	col.a = sky
	var size := mx - mn
	for d in 6:
		var start: int = s.v.size()
		var corners: Array = CORN[d]
		var uvs: Array = UVS[d]
		for c in 4:
			var cp: Vector3 = corners[c]
			s.v.append(mn + cp * size)
			s.n.append(NORM[d])
			s.c.append(col)
			s.uv.append(uvs[c])
			s.uv2.append(Vector2(pat, emit))
		s.i.append_array([start, start + 2, start + 1, start, start + 3, start + 2])
