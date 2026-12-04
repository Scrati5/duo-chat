class_name VoxelPhysics
## Axis-separated AABB vs voxel collision shared by the player and creatures.

## Moves body. state: {pos, vel, on_ground, hit_wall}. half = horizontal half-width.
static func move(world: VoxelWorld, pos: Vector3, vel: Vector3, delta: float, half: float, height: float) -> Dictionary:
	var hit_wall := false
	var on_ground := false
	var d := vel * delta
	# Sub-step large moves to avoid tunnelling.
	var steps := int(ceil(maxf(absf(d.x), maxf(absf(d.y), absf(d.z))) / 0.45)) + 1
	var sd := d / steps
	for i in steps:
		# Y
		pos.y += sd.y
		if _overlaps(world, pos, half, height):
			if sd.y < 0:
				pos.y = floor(pos.y) + 1.0
				on_ground = true
			else:
				pos.y = floor(pos.y + height) - height - 0.001
			vel.y = 0.0
			sd.y = 0.0
		# X
		pos.x += sd.x
		if _overlaps(world, pos, half, height):
			if sd.x > 0:
				pos.x = floor(pos.x + half) - half - 0.001
			else:
				pos.x = floor(pos.x - half) + 1.0 + half + 0.001
			vel.x = 0.0
			sd.x = 0.0
			hit_wall = true
		# Z
		pos.z += sd.z
		if _overlaps(world, pos, half, height):
			if sd.z > 0:
				pos.z = floor(pos.z + half) - half - 0.001
			else:
				pos.z = floor(pos.z - half) + 1.0 + half + 0.001
			vel.z = 0.0
			sd.z = 0.0
			hit_wall = true
	if not on_ground and vel.y <= 0.0:
		on_ground = _overlaps(world, pos - Vector3(0, 0.05, 0), half, height)
	return {"pos": pos, "vel": vel, "on_ground": on_ground, "hit_wall": hit_wall}

static func _overlaps(world: VoxelWorld, pos: Vector3, half: float, height: float) -> bool:
	var x0 := floori(pos.x - half)
	var x1 := floori(pos.x + half)
	var y0 := floori(pos.y)
	var y1 := floori(pos.y + height)
	var z0 := floori(pos.z - half)
	var z1 := floori(pos.z + half)
	for x in range(x0, x1 + 1):
		for z in range(z0, z1 + 1):
			for y in range(y0, y1 + 1):
				if world.is_solid(x, y, z):
					return true
	return false

static func box_hits_block(pos: Vector3, half: float, height: float, b: Vector3i) -> bool:
	return pos.x + half > b.x and pos.x - half < b.x + 1 and pos.z + half > b.z and pos.z - half < b.z + 1 \
		and pos.y + height > b.y and pos.y < b.y + 1

static func block_in_body(world: VoxelWorld, pos: Vector3, half: float, height: float, id: int) -> bool:
	for x in range(floori(pos.x - half), floori(pos.x + half) + 1):
		for z in range(floori(pos.z - half), floori(pos.z + half) + 1):
			for y in range(floori(pos.y), floori(pos.y + height) + 1):
				if world.get_block(x, y, z) == id:
					return true
	return false
