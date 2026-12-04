class_name Appearance
## Character appearance data (plain Dictionary so it saves easily).

const HAIR_STYLES := ["Shaved", "Crop", "Long", "Ponytail", "Crest", "Bun", "Curls", "Braids"]
const FACIAL := ["None", "Beard", "Moustache", "Freckles"]
const HATS := ["None", "Cap", "Beanie", "Wide Hat", "Circlet", "Hood"]
const TOPS := ["Tee", "Long Sleeve", "Hoodie", "Vest", "Robe", "Tunic"]
const BOTTOMS := ["Trousers", "Shorts", "Skirt", "Leggings"]
const SHOES := ["Barefoot", "Boots", "Sandals", "Runners"]
const EXTRAS := ["None", "Cape", "Backpack", "Scarf", "Satchel"]
const PATTERNS := ["Solid", "Stripes", "Checks", "Dots", "Fade", "Zigzag", "Pinstripe"]
const PIECES := ["hat", "top", "bottom", "shoes", "extra"]

const SKIN_TONES := ["#f6d7c3", "#eac0a0", "#d9a27e", "#c68863", "#a96c48", "#8a5236", "#6b3c26", "#4c2a1b", "#b9d6a4", "#a8c4e8"]
const HAIR_COLORS := ["#1d1a17", "#4a2f1d", "#7a4b2a", "#b5793e", "#e2c27a", "#f1eee6", "#a3341f", "#4e7fd0", "#c255b5", "#4fae6a"]
const SWATCHES := ["#e9e4d8", "#2b2b30", "#c2412d", "#e07b2e", "#e8c240", "#5f9e3c", "#2f8a7a", "#3b6fc4", "#6c4bb3", "#c45b9a", "#7a5235", "#8e9aa6"]

static func default_look() -> Dictionary:
	return {
		"skin": Color.html("#d9a27e"), "hair_color": Color.html("#4a2f1d"), "eye_color": Color.html("#3d6b4a"),
		"hair": 1, "facial": 0, "height": 1.0, "build": 1.0, "head": 1.0,
		"hat": {"style": 0, "a": Color.html("#c2412d"), "b": Color.html("#e9e4d8"), "pattern": 0},
		"top": {"style": 0, "a": Color.html("#2f8a7a"), "b": Color.html("#e9e4d8"), "pattern": 1},
		"bottom": {"style": 0, "a": Color.html("#3a3f55"), "b": Color.html("#2b2b30"), "pattern": 0},
		"shoes": {"style": 1, "a": Color.html("#7a5235"), "b": Color.html("#2b2b30"), "pattern": 0},
		"extra": {"style": 0, "a": Color.html("#c2412d"), "b": Color.html("#e8c240"), "pattern": 0},
	}

static func randomize_look() -> Dictionary:
	var l := default_look()
	var rng := RandomNumberGenerator.new()
	rng.randomize()
	l.skin = Color.html(SKIN_TONES[rng.randi() % 8])
	l.hair_color = Color.html(HAIR_COLORS[rng.randi() % HAIR_COLORS.size()])
	l.eye_color = Color.from_hsv(rng.randf(), 0.5, 0.5)
	l.hair = rng.randi() % HAIR_STYLES.size()
	l.facial = rng.randi() % FACIAL.size()
	l.height = rng.randf_range(0.9, 1.1)
	l.build = rng.randf_range(0.85, 1.2)
	l.head = rng.randf_range(0.92, 1.1)
	var counts := {"hat": HATS.size(), "top": TOPS.size(), "bottom": BOTTOMS.size(), "shoes": SHOES.size(), "extra": EXTRAS.size()}
	for p in PIECES:
		l[p].style = rng.randi() % counts[p]
		l[p].a = Color.html(SWATCHES[rng.randi() % SWATCHES.size()])
		l[p].b = Color.html(SWATCHES[rng.randi() % SWATCHES.size()])
		l[p].pattern = rng.randi() % PATTERNS.size() if rng.randf() < 0.6 else 0
	return l

static func styles_for(piece: String) -> Array:
	match piece:
		"hat": return HATS
		"top": return TOPS
		"bottom": return BOTTOMS
		"shoes": return SHOES
		"extra": return EXTRAS
	return []

static func to_save(l: Dictionary) -> Dictionary:
	return l.duplicate(true)

static func from_save(d) -> Dictionary:
	var l := default_look()
	if typeof(d) != TYPE_DICTIONARY:
		return l
	for k in d:
		if l.has(k):
			if typeof(l[k]) == TYPE_DICTIONARY and typeof(d[k]) == TYPE_DICTIONARY:
				for k2 in d[k]:
					l[k][k2] = d[k][k2]
			else:
				l[k] = d[k]
	return l
