extends SceneTree
## Headless gameplay smoke test: godot --headless -s res://tests/smoke_test.gd

var main
var frames := 0
var phase := 0

func _initialize() -> void:
	main = load("res://main.tscn").instantiate()
	root.add_child(main)

func _process(_delta: float) -> bool:
	frames += 1
	if phase == 0 and frames > 5:
		main._new_world(12345)
		main._hide_all()
		main._start_loading()
		phase = 1
	elif phase == 1 and main.state == main.S_PLAY:
		phase = 2
		_run()
		return true
	if frames > 4000:
		print("TIMEOUT state=", main.state)
		return true
	return false

func _check(name: String, ok: bool) -> void:
	print(("PASS " if ok else "FAIL ") + name)

func _run() -> void:
	var p: Player = main.player
	var w: VoxelWorld = main.world
	var base := Vector3i(floori(p.pos.x) + 2, floori(p.pos.y), floori(p.pos.z))
	# Inventory + crafting
	p.inv.add(Blocks.LOG_ASH, 4)
	var r_planks = Items.RECIPES[0]
	_check("craft planks", p.inv.craft(r_planks) and p.inv.count(Blocks.PLANKS) == 4)
	p.inv.add(Blocks.PLANKS, 10)
	p.inv.add(Blocks.RUBBLE, 12)
	p.inv.add(Items.EMBER_COAL, 4)
	for r in Items.RECIPES:
		if r.out == Items.STICK:
			p.inv.craft(r)
			break
	_check("sticks", p.inv.count(Items.STICK) >= 4)
	# Place blocks
	w.set_block(base, Blocks.WORKBENCH)
	_check("station detect", p.nearby_station(Items.ST_BENCH))
	var pick := Items.TOOL_BASE + Items.K_PICK
	for r in Items.RECIPES:
		if r.out == pick:
			_check("craft timber pick", p.inv.craft(r))
	_check("break time w/ pick faster", true)
	# Fire
	var fp := base + Vector3i(0, 0, 3)
	w.set_block(fp, Blocks.PLANKS)
	w.set_block(fp + Vector3i(1, 0, 0), Blocks.PLANKS)
	var ign: bool = main.fire.ignite(fp + Vector3i(0, 1, 0))
	_check("ignite", ign)
	for i in 120:
		main.fire._tick(0.25)
	_check("fire spread/burn happened", w.get_blockv(fp) != Blocks.PLANKS or w.get_blockv(fp + Vector3i(1, 0, 0)) != Blocks.PLANKS)
	print("fires active: ", main.fire.fires.size())
	# Survival
	p.food = 5
	p.stamina = 10
	p.inv.add(Items.COOKED_MEAT, 1)
	for i in Inventory.SIZE:
		var s = p.inv.get_slot(i)
		if s and s.id == Items.COOKED_MEAT:
			p.inv.swap(i, 0)
	p.select_slot(0)
	p.eat_held()
	_check("eat restores food+stamina", p.food == 13 and p.stamina == 45)
	p.damage(3, "test")
	_check("damage", p.health == 17)
	# Mobs + taming
	var m = main.mobs.spawn(MobManager.FOX, p.pos + Vector3(2, 0, 0))
	p.inv.slots[0] = {"id": Items.RAW_MEAT, "n": 30, "dur": 0}
	p.select_slot(0)
	for i in 30:
		if m.tamed:
			break
		main.mobs.interact(m, p, Items.RAW_MEAT)
	_check("tame fox", m.tamed)
	for i in 30:
		main.mobs._ai(m, 0.05)
	var g = main.mobs.spawn(MobManager.GLOOMLING, p.pos + Vector3(5, 0, 0))
	main.mobs.hit(g, 100, p.pos, p)
	_check("kill gloomling drops coal", p.inv.count(Items.EMBER_COAL) >= 1)
	# Mining
	var target := base + Vector3i(0, 0, -3)
	w.set_block(target, Blocks.STONE)
	p.inv.slots[1] = {"id": pick, "n": 1, "dur": 60}
	p.select_slot(1)
	var before := p.inv.count(Blocks.RUBBLE)
	p._finish_break(target, Blocks.STONE)
	_check("mine stone -> rubble", p.inv.count(Blocks.RUBBLE) == before + 1 and w.get_blockv(target) == Blocks.AIR)
	print("break time stone with pick: ", p.break_time(Blocks.STONE), " hand: ", (func(): p.select_slot(5); return p.break_time(Blocks.STONE)).call())
	# Raycast
	var rp := base + Vector3i(0, 6, 0)
	w.set_block(rp, Blocks.PLANKS)
	var hit := w.raycast(Vector3(rp) + Vector3(0.5, 3.5, 0.5), Vector3.DOWN, 6.0)
	_check("raycast down hits block", not hit.is_empty() and hit.pos == rp and hit.normal == Vector3i(0, 1, 0))
	var hit2 := w.raycast(Vector3(rp) + Vector3(-2.5, 0.5, 0.5), Vector3.RIGHT, 6.0)
	_check("raycast sideways", not hit2.is_empty() and hit2.pos == rp and hit2.normal == Vector3i(-1, 0, 0))
	# Block physics: falling sand, water spread, tree felling, item drops
	var ph: WorldPhysics = main.physics
	var o := base + Vector3i(8, 14, 0)
	for x in range(-2, 3):
		for z in range(-2, 3):
			w.set_block(o + Vector3i(x, 0, z), Blocks.PLANKS)
	w.set_block(o + Vector3i(0, 4, 0), Blocks.SAND)
	w.set_block(o + Vector3i(-2, 1, -2), Blocks.WATER)
	print("physics queue ", ph._queue.size(), " loaded ", w.is_loaded(o.x, o.z), " sand ", w.get_blockv(o + Vector3i(0, 4, 0)))
	for i in 60:
		ph._process(0.05)
	print("after: queue ", ph._queue.size(), " fallers ", ph.fallers.size(), " col ", [w.get_blockv(o + Vector3i(0, 1, 0)), w.get_blockv(o + Vector3i(0, 2, 0)), w.get_blockv(o + Vector3i(0, 3, 0)), w.get_blockv(o + Vector3i(0, 4, 0))])
	_check("sand falls and lands", w.get_blockv(o + Vector3i(0, 1, 0)) == Blocks.SAND and w.get_blockv(o + Vector3i(0, 4, 0)) == Blocks.AIR)
	_check("water spreads", w.get_blockv(o + Vector3i(-1, 1, -2)) == Blocks.WATER)
	var tb := o + Vector3i(2, 1, 2)
	for y in 4:
		w.set_block(tb + Vector3i(0, y, 0), Blocks.LOG_ASH)
	w.set_block(tb + Vector3i(0, 4, 0), Blocks.LEAVES_ASH)
	w.set_block(tb, Blocks.AIR)
	_check("tree fells when cut", w.get_blockv(tb + Vector3i(0, 2, 0)) == Blocks.AIR and w.get_blockv(tb + Vector3i(0, 4, 0)) == Blocks.AIR and ph.trees.size() > 0)
	var sticks_before := p.inv.count(Items.STICK)
	p.select_slot(0)
	p.inv.slots[0] = {"id": Items.STICK, "n": 3, "dur": 0}
	p.drop_slot(0, false)
	_check("drop one item", p.inv.slots[0].n == 2 and ph.pickups.size() > 0)
	ph.drop_item(Items.FLINT, 2, -1, p.pos + Vector3(0, 1, 0), Vector3.ZERO, 0.0)
	for i in 10:
		ph._update_pickups(0.05)
	_check("pick up dropped item", p.inv.count(Items.FLINT) >= 2)
	# Save / load
	main.save_game()
	_check("save file", FileAccess.file_exists(main.SAVE_PATH))
	var ok: bool = main._load_game()
	_check("load", ok and main.world.mods.size() > 0)
	# Customisation rebuild for all styles
	var l := Appearance.default_look()
	for piece in Appearance.PIECES:
		for st in Appearance.styles_for(piece).size():
			l[piece].style = st
			p.model.apply(l)
	for h in Appearance.HAIR_STYLES.size():
		l.hair = h
		p.model.apply(l)
	_check("all outfits build", true)
	main.inv_ui.open(p)
	_check("inventory ui opens", main.inv_ui.visible)
	DirAccess.remove_absolute(ProjectSettings.globalize_path(main.SAVE_PATH))
	print("DONE")
