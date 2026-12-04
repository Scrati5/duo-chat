class_name Inventory
extends RefCounted

const SIZE := 32
const HOTBAR := 8

var slots: Array = []   # each: null or {"id", "n", "dur"}
var selected := 0
signal changed

func _init() -> void:
	slots.resize(SIZE)

func get_slot(i: int):
	return slots[i]

func held():
	return slots[selected]

func held_id() -> int:
	var s = slots[selected]
	return s.id if s != null else 0

func add(id: int, n: int = 1) -> int:
	## Returns how many didn't fit.
	var max_n := Items.stack_size(id)
	for i in SIZE:
		var s = slots[i]
		if s != null and s.id == id and s.n < max_n:
			var put := mini(n, max_n - s.n)
			s.n += put
			n -= put
			if n <= 0:
				changed.emit()
				return 0
	for i in SIZE:
		if slots[i] == null:
			var put := mini(n, max_n)
			slots[i] = {"id": id, "n": put, "dur": Items.max_durability(id)}
			n -= put
			if n <= 0:
				changed.emit()
				return 0
	changed.emit()
	return n

func count(id: int) -> int:
	var c := 0
	for s in slots:
		if s != null and s.id == id:
			c += s.n
	return c

func remove(id: int, n: int) -> bool:
	if count(id) < n:
		return false
	for i in range(SIZE - 1, -1, -1):
		var s = slots[i]
		if s != null and s.id == id:
			var take := mini(n, s.n)
			s.n -= take
			n -= take
			if s.n <= 0:
				slots[i] = null
			if n <= 0:
				break
	changed.emit()
	return true

func consume_held(n: int = 1) -> void:
	var s = slots[selected]
	if s == null:
		return
	s.n -= n
	if s.n <= 0:
		slots[selected] = null
	changed.emit()

func replace_held(id: int) -> void:
	var s = slots[selected]
	if s != null and s.n > 1:
		s.n -= 1
		if add(id, 1) > 0:
			s.n += 1
	else:
		slots[selected] = {"id": id, "n": 1, "dur": Items.max_durability(id)}
	changed.emit()

func wear_held() -> bool:
	## Returns true if the tool broke.
	var s = slots[selected]
	if s == null or s.dur <= 0:
		return false
	s.dur -= 1
	if s.dur <= 0:
		slots[selected] = null
		changed.emit()
		return true
	changed.emit()
	return false

## Move a stack out of the hotbar into the backpack. Returns false if it had to be discarded.
func stow(i: int) -> bool:
	if slots[i] == null:
		return true
	for j in range(HOTBAR, SIZE):
		if slots[j] == null:
			slots[j] = slots[i]
			slots[i] = null
			changed.emit()
			return true
	slots[i] = null
	changed.emit()
	return false

func swap(a: int, b: int) -> void:
	var t = slots[a]
	slots[a] = slots[b]
	slots[b] = t
	changed.emit()

func can_craft(r: Dictionary) -> bool:
	for id in r.needs:
		if count(id) < r.needs[id]:
			return false
	return true

func craft(r: Dictionary) -> bool:
	if not can_craft(r):
		return false
	for id in r.needs:
		remove(id, r.needs[id])
	var left := add(r.out, r.n)
	return left == 0

func to_data() -> Array:
	return slots.duplicate(true)

func from_data(d: Array) -> void:
	slots = d.duplicate(true)
	slots.resize(SIZE)
	changed.emit()
