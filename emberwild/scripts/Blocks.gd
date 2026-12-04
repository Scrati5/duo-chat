class_name Blocks
## Static block registry. Pure data so worker threads can read it safely.

enum { AIR, GRASS, DIRT, STONE, RUBBLE, SAND, SANDSTONE, GRAVEL, SNOW, ICE, CLAY,
	LOG_ASH, LEAVES_ASH, LOG_FIR, LEAVES_FIR, LOG_PALE, LEAVES_PALE, PLANKS, CACTUS, WATER,
	COAL_ORE, IRON_ORE, GLIMMER_ORE, GLASS, BRICK, WORKBENCH, KILN, CAMPFIRE, TORCH, FIRE,
	TALL_GRASS, FLOWER_RED, FLOWER_GOLD, BERRY_BUSH, DRY_BUSH, MUD, MOSS_STONE, DEEPSTONE,
	RUST_SAND, OCHRE, DARK_PLANKS, THATCH, ASH_PILE,
	SEAGRASS, KELP, SEA_FAN, CORAL_RED, CORAL_BLUE, CORAL_GOLD, SEASTONE, CHEST, GLOWSHELL,
	FERN, MUSHROOM, BLUEBELL, REED, HEATHER, COUNT }

enum { R_NONE, R_CUBE, R_CROSS, R_WATER, R_TORCH }
enum { T_NONE, T_PICK, T_AXE, T_SHOVEL }

static var NAME := PackedStringArray()
static var C_TOP: Array[Color] = []
static var C_SIDE: Array[Color] = []
static var C_BOT: Array[Color] = []
static var RENDER := PackedByteArray()
static var SOLID := PackedByteArray()
static var OPAQUE := PackedByteArray()
static var HARD := PackedFloat32Array()
static var TOOL := PackedByteArray()
static var TIER := PackedByteArray()
static var DROP := PackedInt32Array()
static var FLAME := PackedFloat32Array()   # chance per fire tick to catch
static var LIGHT := PackedFloat32Array()   # omni light range (0 = none)
static var EMIT := PackedFloat32Array()    # self-illumination in mesh
static var NATURAL := PackedByteArray()   # terrain that gets smoothed into slopes
static var WET := PackedByteArray()       # underwater plants: the cell still counts as water
static var _ready := false

static func _def(id: int, name: String, top: Color, side: Color, bot: Color, render: int, solid: bool,
		opaque: bool, hard: float, tool: int, tier: int, drop: int, flame: float = 0.0,
		light: float = 0.0, emit: float = 0.0) -> void:
	NAME[id] = name
	C_TOP[id] = top
	C_SIDE[id] = side
	C_BOT[id] = bot
	RENDER[id] = render
	SOLID[id] = 1 if solid else 0
	OPAQUE[id] = 1 if opaque else 0
	HARD[id] = hard
	TOOL[id] = tool
	TIER[id] = tier
	DROP[id] = drop
	FLAME[id] = flame
	LIGHT[id] = light
	EMIT[id] = emit

static func init() -> void:
	if _ready:
		return
	_ready = true
	NAME.resize(COUNT)
	C_TOP.resize(COUNT); C_SIDE.resize(COUNT); C_BOT.resize(COUNT)
	RENDER.resize(COUNT); SOLID.resize(COUNT); OPAQUE.resize(COUNT); HARD.resize(COUNT)
	TOOL.resize(COUNT); TIER.resize(COUNT); DROP.resize(COUNT); FLAME.resize(COUNT)
	LIGHT.resize(COUNT); EMIT.resize(COUNT); NATURAL.resize(COUNT); WET.resize(COUNT)
	_def(AIR, "Air", Color(0,0,0,0), Color(0,0,0,0), Color(0,0,0,0), R_NONE, false, false, 0, T_NONE, 0, -1)
	_def(GRASS, "Turf", Color.html("#78a852"), Color.html("#86643f"), Color.html("#7a5a3a"), R_CUBE, true, true, 0.7, T_SHOVEL, 0, DIRT, 0.05)
	_def(DIRT, "Loam", Color.html("#80603f"), Color.html("#80603f"), Color.html("#80603f"), R_CUBE, true, true, 0.6, T_SHOVEL, 0, DIRT)
	_def(STONE, "Slate", Color.html("#8a8f96"), Color.html("#80858c"), Color.html("#787d84"), R_CUBE, true, true, 2.2, T_PICK, 1, RUBBLE)
	_def(RUBBLE, "Rubble", Color.html("#767a80"), Color.html("#6e7278"), Color.html("#666a70"), R_CUBE, true, true, 2.4, T_PICK, 1, RUBBLE)
	_def(SAND, "Sand", Color.html("#e3d39a"), Color.html("#dccb90"), Color.html("#d4c388"), R_CUBE, true, true, 0.5, T_SHOVEL, 0, SAND)
	_def(SANDSTONE, "Duneplate", Color.html("#d8c286"), Color.html("#cdb67a"), Color.html("#c4ad72"), R_CUBE, true, true, 1.6, T_PICK, 1, SANDSTONE)
	_def(GRAVEL, "Gravel", Color.html("#8d8580"), Color.html("#857d78"), Color.html("#7d7570"), R_CUBE, true, true, 0.7, T_SHOVEL, 0, GRAVEL)
	_def(SNOW, "Frost Turf", Color.html("#f2f6fb"), Color.html("#9c8a74"), Color.html("#7a5a3a"), R_CUBE, true, true, 0.6, T_SHOVEL, 0, DIRT)
	_def(ICE, "Rime", Color.html("#a9d4f0"), Color.html("#9ccbea"), Color.html("#93c2e0"), R_CUBE, true, true, 0.8, T_PICK, 0, -1)
	_def(CLAY, "Clay", Color.html("#9fa7b5"), Color.html("#98a0ae"), Color.html("#9099a6"), R_CUBE, true, true, 0.6, T_SHOVEL, 0, CLAY)
	_def(LOG_ASH, "Ashwood Log", Color.html("#b39466"), Color.html("#7d6044"), Color.html("#b39466"), R_CUBE, true, true, 1.8, T_AXE, 0, LOG_ASH, 0.02)
	_def(LEAVES_ASH, "Ashwood Leaves", Color.html("#4d8f3a"), Color.html("#4a8a37"), Color.html("#3f7a30"), R_CUBE, true, true, 0.25, T_NONE, 0, -1, 0.15)
	_def(LOG_FIR, "Fir Log", Color.html("#9d7a52"), Color.html("#4a3523"), Color.html("#9d7a52"), R_CUBE, true, true, 1.8, T_AXE, 0, LOG_FIR, 0.02)
	_def(LEAVES_FIR, "Fir Needles", Color.html("#2f6448"), Color.html("#2c5e44"), Color.html("#25523a"), R_CUBE, true, true, 0.25, T_NONE, 0, -1, 0.15)
	_def(LOG_PALE, "Paleberk Log", Color.html("#d9cfb8"), Color.html("#e6e0d2"), Color.html("#d9cfb8"), R_CUBE, true, true, 1.8, T_AXE, 0, LOG_PALE, 0.02)
	_def(LEAVES_PALE, "Paleberk Leaves", Color.html("#9cc157"), Color.html("#94b951"), Color.html("#84a748"), R_CUBE, true, true, 0.25, T_NONE, 0, -1, 0.15)
	_def(PLANKS, "Planks", Color.html("#c49a62"), Color.html("#bb915a"), Color.html("#b28852"), R_CUBE, true, true, 1.5, T_AXE, 0, PLANKS, 0.04)
	_def(CACTUS, "Spinecactus", Color.html("#5f9a46"), Color.html("#4f8a3a"), Color.html("#4f8a3a"), R_CUBE, true, true, 0.5, T_NONE, 0, CACTUS)
	_def(WATER, "Water", Color.html("#2f7fbf"), Color.html("#2f7fbf"), Color.html("#2f7fbf"), R_WATER, false, false, -1, T_NONE, 0, -1)
	_def(COAL_ORE, "Emberite Ore", Color.html("#8a8f96"), Color.html("#80858c"), Color.html("#787d84"), R_CUBE, true, true, 2.6, T_PICK, 1, 256)
	_def(IRON_ORE, "Ironvein Ore", Color.html("#8a8f96"), Color.html("#80858c"), Color.html("#787d84"), R_CUBE, true, true, 3.2, T_PICK, 2, 257)
	_def(GLIMMER_ORE, "Glimmer Ore", Color.html("#5f6470"), Color.html("#5a5f6a"), Color.html("#545964"), R_CUBE, true, true, 4.0, T_PICK, 3, 258, 0.0, 3.0, 0.35)
	_def(GLASS, "Glass", Color.html("#d6eef5"), Color.html("#d6eef5"), Color.html("#d6eef5"), R_CUBE, true, false, 0.4, T_NONE, 0, -1)
	_def(BRICK, "Kilnbrick", Color.html("#a5523e"), Color.html("#9c4b38"), Color.html("#924533"), R_CUBE, true, true, 2.4, T_PICK, 1, BRICK)
	_def(WORKBENCH, "Workbench", Color.html("#b78a52"), Color.html("#7c5733"), Color.html("#6b4a2b"), R_CUBE, true, true, 1.6, T_AXE, 0, WORKBENCH, 0.03)
	_def(KILN, "Kiln", Color.html("#5b4f4a"), Color.html("#8c5040"), Color.html("#5b4f4a"), R_CUBE, true, true, 2.6, T_PICK, 1, KILN, 0.0, 6.0, 0.15)
	_def(CAMPFIRE, "Campfire", Color.html("#6a4a2e"), Color.html("#4a3320"), Color.html("#4a3320"), R_TORCH, true, false, 0.8, T_AXE, 0, CAMPFIRE, 0.0, 10.0, 0.8)
	_def(TORCH, "Torch", Color.html("#ffd36b"), Color.html("#7a5532"), Color.html("#7a5532"), R_TORCH, false, false, 0.05, T_NONE, 0, TORCH, 0.0, 9.0, 1.0)
	_def(FIRE, "Fire", Color.html("#ff8a2a"), Color.html("#ff8a2a"), Color.html("#ff8a2a"), R_NONE, false, false, 0.05, T_NONE, 0, -1, 0.0, 8.0, 1.0)
	_def(TALL_GRASS, "Tall Grass", Color.html("#6a8f3e"), Color.html("#6a8f3e"), Color.html("#6a8f3e"), R_CROSS, false, false, 0.05, T_NONE, 0, -1, 0.32)
	_def(FLOWER_RED, "Embercup", Color.html("#e0483a"), Color.html("#e0483a"), Color.html("#e0483a"), R_CROSS, false, false, 0.05, T_NONE, 0, FLOWER_RED, 0.4)
	_def(FLOWER_GOLD, "Sunbell", Color.html("#f2c230"), Color.html("#f2c230"), Color.html("#f2c230"), R_CROSS, false, false, 0.05, T_NONE, 0, FLOWER_GOLD, 0.4)
	_def(BERRY_BUSH, "Duskberry Bush", Color.html("#3f7a3a"), Color.html("#3f7a3a"), Color.html("#3f7a3a"), R_CROSS, false, false, 0.2, T_NONE, 0, 270, 0.4)
	_def(DRY_BUSH, "Dry Bush", Color.html("#a07c4a"), Color.html("#a07c4a"), Color.html("#a07c4a"), R_CROSS, false, false, 0.05, T_NONE, 0, 259, 0.6)
	_def(MUD, "Mire", Color.html("#4f4232"), Color.html("#4a3e2f"), Color.html("#45392b"), R_CUBE, true, true, 0.6, T_SHOVEL, 0, MUD)
	_def(MOSS_STONE, "Mosslate", Color.html("#6d8a5a"), Color.html("#717a72"), Color.html("#6b716b"), R_CUBE, true, true, 2.2, T_PICK, 1, MOSS_STONE)
	_def(DEEPSTONE, "Deepstone", Color.html("#2d2b33"), Color.html("#2a2830"), Color.html("#26242c"), R_CUBE, true, true, -1, T_PICK, 9, -1)
	_def(RUST_SAND, "Rust Sand", Color.html("#c8703c"), Color.html("#bf6936"), Color.html("#b56332"), R_CUBE, true, true, 0.5, T_SHOVEL, 0, RUST_SAND)
	_def(OCHRE, "Ochre Stone", Color.html("#c98a4b"), Color.html("#b9773f"), Color.html("#a96a37"), R_CUBE, true, true, 1.8, T_PICK, 1, OCHRE)
	_def(DARK_PLANKS, "Fir Planks", Color.html("#7e5a38"), Color.html("#755332"), Color.html("#6c4c2e"), R_CUBE, true, true, 1.5, T_AXE, 0, DARK_PLANKS, 0.04)
	_def(THATCH, "Thatch", Color.html("#d2b05a"), Color.html("#c7a450"), Color.html("#bb9848"), R_CUBE, true, true, 0.4, T_NONE, 0, THATCH, 0.3)
	_def(ASH_PILE, "Ash", Color.html("#59575a"), Color.html("#535154"), Color.html("#4d4b4e"), R_CUBE, true, true, 0.4, T_SHOVEL, 0, -1)
	_def(SEAGRASS, "Seagrass", Color.html("#3f8a4a"), Color.html("#3f8a4a"), Color.html("#3f8a4a"), R_CROSS, false, false, 0.05, T_NONE, 0, SEAGRASS)
	_def(KELP, "Kelp", Color.html("#5a7a2a"), Color.html("#5a7a2a"), Color.html("#5a7a2a"), R_CROSS, false, false, 0.05, T_NONE, 0, KELP)
	_def(SEA_FAN, "Sea Fan", Color.html("#d8508a"), Color.html("#d8508a"), Color.html("#d8508a"), R_CROSS, false, false, 0.05, T_NONE, 0, SEA_FAN)
	_def(CORAL_RED, "Ember Coral", Color.html("#e0604a"), Color.html("#d4553f"), Color.html("#c24a36"), R_CUBE, true, true, 0.9, T_PICK, 0, CORAL_RED)
	_def(CORAL_BLUE, "Tide Coral", Color.html("#4a8fd8"), Color.html("#4384cc"), Color.html("#3c78bc"), R_CUBE, true, true, 0.9, T_PICK, 0, CORAL_BLUE)
	_def(CORAL_GOLD, "Sun Coral", Color.html("#f0b640"), Color.html("#e4a936"), Color.html("#d49c30"), R_CUBE, true, true, 0.9, T_PICK, 0, CORAL_GOLD)
	_def(SEASTONE, "Seastone", Color.html("#4f6a6c"), Color.html("#486264"), Color.html("#415a5c"), R_CUBE, true, true, 2.4, T_PICK, 1, SEASTONE)
	_def(CHEST, "Sunken Chest", Color.html("#6e4a2a"), Color.html("#6a4628"), Color.html("#5e3e22"), R_CUBE, true, true, 1.2, T_AXE, 0, -1)
	_def(GLOWSHELL, "Glowshell", Color.html("#bfe8e0"), Color.html("#b4ded6"), Color.html("#a8d2ca"), R_CUBE, true, true, 0.6, T_PICK, 0, GLOWSHELL, 0.0, 7.0, 0.6)
	_def(FERN, "Fern", Color.html("#4f8a3a"), Color.html("#4f8a3a"), Color.html("#4f8a3a"), R_CROSS, false, false, 0.05, T_NONE, 0, -1, 0.35)
	_def(MUSHROOM, "Redcap", Color.html("#c8322a"), Color.html("#c8322a"), Color.html("#c8322a"), R_CROSS, false, false, 0.05, T_NONE, 0, MUSHROOM, 0.2)
	_def(BLUEBELL, "Bluebell", Color.html("#6a6ae0"), Color.html("#6a6ae0"), Color.html("#6a6ae0"), R_CROSS, false, false, 0.05, T_NONE, 0, BLUEBELL, 0.4)
	_def(REED, "Reed", Color.html("#7a9a4a"), Color.html("#7a9a4a"), Color.html("#7a9a4a"), R_CROSS, false, false, 0.05, T_NONE, 0, -1, 0.5)
	_def(HEATHER, "Heather", Color.html("#a0509a"), Color.html("#a0509a"), Color.html("#a0509a"), R_CROSS, false, false, 0.05, T_NONE, 0, HEATHER, 0.4)

	for id in [SEAGRASS, KELP, SEA_FAN]:
		WET[id] = 1
	for id in [GRASS, DIRT, STONE, SAND, SANDSTONE, GRAVEL, SNOW, CLAY, MUD, RUST_SAND, OCHRE, MOSS_STONE, COAL_ORE, IRON_ORE, GLIMMER_ORE, RUBBLE, SEASTONE, CORAL_RED, CORAL_BLUE, CORAL_GOLD]:
		NATURAL[id] = 1
	# Foliage and trunks no longer hide neighbouring faces (rendered as cut-out canopies / round trunks).
	for id in [LEAVES_ASH, LEAVES_FIR, LEAVES_PALE, LOG_ASH, LOG_FIR, LOG_PALE]:
		OPAQUE[id] = 0

static func is_log(id: int) -> bool:
	return id == LOG_ASH or id == LOG_FIR or id == LOG_PALE

static func is_leaves(id: int) -> bool:
	return id == LEAVES_ASH or id == LEAVES_FIR or id == LEAVES_PALE

static func is_coral(id: int) -> bool:
	return id == CORAL_RED or id == CORAL_BLUE or id == CORAL_GOLD

## Water, or a cell holding an underwater plant.
static func is_wet(id: int) -> bool:
	return id == WATER or WET[id] == 1

static func is_ore(id: int) -> bool:
	return id == COAL_ORE or id == IRON_ORE or id == GLIMMER_ORE

static func ore_color(id: int) -> Color:
	match id:
		COAL_ORE: return Color.html("#e0652a")
		IRON_ORE: return Color.html("#d8b08c")
		GLIMMER_ORE: return Color.html("#6fe8ff")
	return Color.WHITE
