class_name Items
## Item + recipe registry. Ids < 256 are block items (same id as the block).

const EMBER_COAL := 256
const RAW_IRON := 257
const GLIMMER := 258
const STICK := 259
const IRON_INGOT := 260
const FLINT := 261
const FIBER := 263
const DUSKBERRY := 270
const ASHFRUIT := 271
const RAW_MEAT := 272
const COOKED_MEAT := 273
const RAW_FISH := 274
const COOKED_FISH := 275
const CACTUS_FLESH := 276
const SEALED_RATION := 284
const PEARL := 285
const ANCIENT_COIN := 286
const CUP := 280
const CUP_WATER := 281
const HERB_TEA := 282
const FIRE_STRIKER := 290
const TOOL_BASE := 300   # 300 + (tier-1)*4 + kind

enum { K_PICK, K_AXE, K_SHOVEL, K_BLADE }
const TIER_NAMES := ["Timber", "Flint", "Iron", "Glimmer"]
const KIND_NAMES := ["Pick", "Hatchet", "Spade", "Blade"]
const TIER_COLORS := [Color(0.72, 0.55, 0.33), Color(0.55, 0.56, 0.6), Color(0.86, 0.86, 0.9), Color(0.45, 0.92, 1.0)]
const TIER_SPEED := [2.0, 4.0, 6.5, 10.0]
const TIER_DUR := [60, 130, 260, 700]

enum { ST_NONE, ST_BENCH, ST_KILN, ST_FIRE }
const STATION_NAMES := ["", "Workbench", "Kiln", "Fire"]

static var _names := {}
static var _food := {}   # id -> [food, water, stamina, health]
static var RECIPES: Array = []
static var _ready := false

static func init() -> void:
	if _ready:
		return
	_ready = true
	Blocks.init()
	_names = {
		EMBER_COAL: "Ember Coal", RAW_IRON: "Raw Iron", GLIMMER: "Glimmer Shard", STICK: "Stick",
		IRON_INGOT: "Iron Ingot", FLINT: "Flint", FIBER: "Plant Fiber", DUSKBERRY: "Duskberries",
		ASHFRUIT: "Ashfruit", RAW_MEAT: "Raw Meat", COOKED_MEAT: "Roast Meat", CACTUS_FLESH: "Cactus Flesh",
		CUP: "Wooden Cup", CUP_WATER: "Cup of Water", HERB_TEA: "Herb Tea", FIRE_STRIKER: "Fire Striker",
		RAW_FISH: "Raw Fish", COOKED_FISH: "Grilled Fish", SEALED_RATION: "Sealed Ration", PEARL: "Pearl",
		ANCIENT_COIN: "Ancient Coin",
	}
	for t in 4:
		for k in 4:
			_names[TOOL_BASE + t * 4 + k] = "%s %s" % [TIER_NAMES[t], KIND_NAMES[k]]
	#            food water stamina health
	_food = {
		DUSKBERRY: [3, 1, 15, 0], ASHFRUIT: [4, 1, 20, 0], RAW_MEAT: [2, 0, 5, -2],
		COOKED_MEAT: [8, 0, 35, 2], CACTUS_FLESH: [1, 4, 10, -1], CUP_WATER: [0, 8, 25, 0],
		HERB_TEA: [2, 8, 60, 4], RAW_FISH: [2, 0, 5, -1], COOKED_FISH: [7, 1, 30, 2],
		SEALED_RATION: [10, 6, 70, 6], Blocks.KELP: [1, 1, 8, 0],
	}
	var B := Blocks
	RECIPES = [
		_r(B.PLANKS, 4, {B.LOG_ASH: 1}), _r(B.PLANKS, 4, {B.LOG_PALE: 1}), _r(B.DARK_PLANKS, 4, {B.LOG_FIR: 1}),
		_r(STICK, 4, {B.PLANKS: 2}), _r(STICK, 4, {B.DARK_PLANKS: 2}),
		_r(B.WORKBENCH, 1, {B.PLANKS: 4}),
		_r(B.CAMPFIRE, 1, {STICK: 4, B.RUBBLE: 2}),
		_r(B.TORCH, 4, {STICK: 1, EMBER_COAL: 1}),
		_r(B.THATCH, 2, {FIBER: 4}),
		_r(CUP, 1, {B.PLANKS: 2}, ST_BENCH),
		_r(B.KILN, 1, {B.RUBBLE: 8}, ST_BENCH),
		_r(FIRE_STRIKER, 1, {FLINT: 1, IRON_INGOT: 1}, ST_BENCH),
		_r(B.SANDSTONE, 2, {B.SAND: 4}, ST_BENCH),
		_r(B.GLASS, 1, {B.SAND: 2}, ST_KILN),
		_r(IRON_INGOT, 1, {RAW_IRON: 1, EMBER_COAL: 1}, ST_KILN),
		_r(B.BRICK, 2, {B.CLAY: 2}, ST_KILN),
		_r(COOKED_MEAT, 1, {RAW_MEAT: 1}, ST_FIRE),
		_r(COOKED_FISH, 1, {RAW_FISH: 1}, ST_FIRE),
		_r(B.GLOWSHELL, 1, {PEARL: 2}, ST_BENCH),
		_r(IRON_INGOT, 2, {ANCIENT_COIN: 6}, ST_KILN),
		_r(HERB_TEA, 1, {CUP_WATER: 1, B.FLOWER_RED: 1}, ST_FIRE),
		_r(HERB_TEA, 1, {CUP_WATER: 1, B.FLOWER_GOLD: 1}, ST_FIRE),
	]
	var mats := [B.PLANKS, B.RUBBLE, IRON_INGOT, GLIMMER]
	for t in 4:
		var m: int = mats[t]
		var base := TOOL_BASE + t * 4
		var extra := {} if t < 3 else {IRON_INGOT: 1}
		RECIPES.append(_r(base + K_PICK, 1, _merge({m: 3, STICK: 2}, extra), ST_BENCH))
		RECIPES.append(_r(base + K_AXE, 1, _merge({m: 3, STICK: 2}, extra), ST_BENCH))
		RECIPES.append(_r(base + K_SHOVEL, 1, _merge({m: 1, STICK: 2}, extra), ST_BENCH))
		RECIPES.append(_r(base + K_BLADE, 1, _merge({m: 2, STICK: 1}, extra), ST_BENCH))

## Loot from a sunken chest at p (deterministic per chest). Returns [[id, n], ...].
static func chest_loot(p: Vector3i) -> Array:
	var rng := RandomNumberGenerator.new()
	rng.seed = hash(p) ^ 0x5eed
	var out: Array = []
	out.append([SEALED_RATION, rng.randi_range(1, 3)])
	out.append([ANCIENT_COIN, rng.randi_range(2, 7)])
	if rng.randf() < 0.55: out.append([IRON_INGOT, rng.randi_range(1, 4)])
	if rng.randf() < 0.35: out.append([PEARL, rng.randi_range(1, 2)])
	if rng.randf() < 0.15: out.append([GLIMMER, rng.randi_range(2, 4)])
	if rng.randf() < 0.7:
		var gear := [TOOL_BASE + 4 + K_BLADE, TOOL_BASE + 8 + K_BLADE, TOOL_BASE + 8 + K_AXE, TOOL_BASE + 4 + K_AXE,
			TOOL_BASE + 8 + K_PICK, TOOL_BASE + 8 + K_SHOVEL]
		var g: int = gear[rng.randi() % gear.size()]
		if rng.randf() < 0.1:
			g = TOOL_BASE + 12 + K_BLADE
		out.append([g, 1])
	return out

static func _merge(a: Dictionary, b: Dictionary) -> Dictionary:
	var d := a.duplicate()
	for k in b:
		d[k] = b[k]
	return d

static func _r(out: int, n: int, needs: Dictionary, station: int = ST_NONE) -> Dictionary:
	return {"out": out, "n": n, "needs": needs, "station": station}

static func name_of(id: int) -> String:
	if id < 256:
		return Blocks.NAME[id] if id >= 0 and id < Blocks.COUNT else "?"
	return _names.get(id, "Item %d" % id)

static func is_block(id: int) -> bool:
	return id > 0 and id < 256

static func is_placeable(id: int) -> bool:
	return is_block(id) and id != Blocks.WATER and id != Blocks.FIRE

static func is_tool_item(id: int) -> bool:
	return id >= TOOL_BASE and id < TOOL_BASE + 16

static func tool_kind(id: int) -> int:
	return (id - TOOL_BASE) % 4 if is_tool_item(id) else -1

static func tool_tier(id: int) -> int:
	return (id - TOOL_BASE) / 4 + 1 if is_tool_item(id) else 0

static func max_durability(id: int) -> int:
	if is_tool_item(id):
		return TIER_DUR[tool_tier(id) - 1]
	if id == FIRE_STRIKER:
		return 64
	return 0

static func stack_size(id: int) -> int:
	if max_durability(id) > 0:
		return 1
	if id == CUP or id == CUP_WATER or id == HERB_TEA:
		return 8
	if id == SEALED_RATION:
		return 16
	return 64

static func is_consumable(id: int) -> bool:
	return _food.has(id)

static func food_values(id: int) -> Array:
	return _food.get(id, [0, 0, 0, 0])

static func attack_damage(id: int) -> float:
	if is_tool_item(id):
		var t := tool_tier(id)
		return (3.0 + t * 1.5) if tool_kind(id) == K_BLADE else (1.5 + t * 0.6)
	return 1.0

## Matching block tool kind (Blocks.T_*) for a tool item.
static func tool_block_type(id: int) -> int:
	match tool_kind(id):
		K_PICK: return Blocks.T_PICK
		K_AXE: return Blocks.T_AXE
		K_SHOVEL: return Blocks.T_SHOVEL
	return Blocks.T_NONE

static func item_color(id: int) -> Color:
	if id < 256 and id > 0:
		return Blocks.C_SIDE[id]
	if is_tool_item(id):
		return TIER_COLORS[tool_tier(id) - 1]
	match id:
		EMBER_COAL: return Color(0.25, 0.2, 0.2)
		RAW_IRON: return Color(0.75, 0.6, 0.48)
		GLIMMER: return Color(0.45, 0.92, 1.0)
		STICK: return Color(0.55, 0.4, 0.24)
		IRON_INGOT: return Color(0.85, 0.86, 0.9)
		FLINT: return Color(0.3, 0.3, 0.34)
		FIBER: return Color(0.6, 0.75, 0.35)
		DUSKBERRY: return Color(0.45, 0.2, 0.6)
		ASHFRUIT: return Color(0.95, 0.55, 0.25)
		RAW_MEAT: return Color(0.85, 0.35, 0.35)
		COOKED_MEAT: return Color(0.6, 0.35, 0.2)
		CACTUS_FLESH: return Color(0.6, 0.85, 0.5)
		CUP: return Color(0.7, 0.52, 0.32)
		CUP_WATER: return Color(0.3, 0.6, 0.95)
		HERB_TEA: return Color(0.75, 0.55, 0.25)
		FIRE_STRIKER: return Color(0.9, 0.5, 0.2)
		RAW_FISH: return Color(0.55, 0.7, 0.8)
		COOKED_FISH: return Color(0.8, 0.55, 0.3)
		SEALED_RATION: return Color(0.6, 0.62, 0.55)
		PEARL: return Color(0.95, 0.93, 0.98)
		ANCIENT_COIN: return Color(0.95, 0.75, 0.25)
	return Color.MAGENTA
