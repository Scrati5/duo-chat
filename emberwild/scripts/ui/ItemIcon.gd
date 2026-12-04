class_name ItemIcon
extends Control
## Draws an item glyph procedurally (isometric cubes for blocks, simple shapes for items).

var item_id := 0
var count := 0
var durability := -1
var max_durability := 0
var selected := false
var show_frame := true

func _init() -> void:
	mouse_filter = Control.MOUSE_FILTER_PASS

func set_item(slot) -> void:
	if slot == null:
		item_id = 0
		count = 0
		durability = -1
	else:
		item_id = slot.id
		count = slot.n
		durability = slot.dur
		max_durability = Items.max_durability(slot.id)
	queue_redraw()

func _draw() -> void:
	var r := Rect2(Vector2.ZERO, size)
	if show_frame:
		var bg := Color(0.1, 0.08, 0.08, 0.75)
		draw_style_box(UiKit.sb(bg, 10, 3 if selected else 2, UiKit.ACCENT if selected else Color(0.4, 0.3, 0.25, 0.7), 0), r)
	ItemIcon.draw_item(self, item_id, r.grow(-size.x * 0.14), count, durability, max_durability)

static func draw_item(ci: CanvasItem, id: int, r: Rect2, count := 0, dur := -1, maxd := 0) -> void:
	if id <= 0:
		return
	var c := r.get_center()
	var s := r.size.x * 0.5
	if Items.is_block(id):
		if Blocks.RENDER[id] == Blocks.R_CROSS:
			var col := Blocks.C_TOP[id]
			var green := Color(0.35, 0.62, 0.28)
			ci.draw_line(c + Vector2(0, s * 0.9), c + Vector2(0, -s * 0.3), green, s * 0.12)
			ci.draw_line(c + Vector2(0, s * 0.5), c + Vector2(-s * 0.5, s * 0.1), green, s * 0.1)
			ci.draw_line(c + Vector2(0, s * 0.6), c + Vector2(s * 0.5, s * 0.2), green, s * 0.1)
			ci.draw_circle(c + Vector2(0, -s * 0.45), s * 0.35, col)
		elif id == Blocks.TORCH:
			ci.draw_line(c + Vector2(0, s * 0.9), c + Vector2(0, -s * 0.3), Blocks.C_SIDE[id], s * 0.22)
			ci.draw_circle(c + Vector2(0, -s * 0.5), s * 0.28, Color(1.0, 0.7, 0.25))
			ci.draw_circle(c + Vector2(0, -s * 0.55), s * 0.14, Color(1.0, 0.95, 0.7))
		else:
			var top := Blocks.C_TOP[id]
			var side := Blocks.C_SIDE[id]
			var w := s * 0.9
			var h := s * 0.5
			var p0 := c + Vector2(0, -s * 0.95)
			var pl := c + Vector2(-w, -s * 0.95 + h)
			var pr := c + Vector2(w, -s * 0.95 + h)
			var pc := c + Vector2(0, -s * 0.95 + h * 2.0)
			var down := Vector2(0, s * 1.0)
			ci.draw_colored_polygon(PackedVector2Array([p0, pr, pc, pl]), top)
			ci.draw_colored_polygon(PackedVector2Array([pl, pc, pc + down, pl + down]), side.darkened(0.12))
			ci.draw_colored_polygon(PackedVector2Array([pc, pr, pr + down, pc + down]), side.darkened(0.3))
			if Blocks.is_ore(id):
				var oc := Blocks.ore_color(id)
				for o in [Vector2(-0.45, 0.35), Vector2(-0.2, 0.7), Vector2(0.4, 0.45), Vector2(0.25, 0.85), Vector2(0.0, -0.45)]:
					ci.draw_circle(c + o * s, s * 0.09, oc)
			if id == Blocks.GRASS:
				ci.draw_colored_polygon(PackedVector2Array([pl, pc, pc + down * 0.22, pl + down * 0.22]), Color(0.38, 0.62, 0.26))
				ci.draw_colored_polygon(PackedVector2Array([pc, pr, pr + down * 0.22, pc + down * 0.22]), Color(0.3, 0.52, 0.2))
	elif Items.is_tool_item(id) or id == Items.FIRE_STRIKER:
		var head := Items.item_color(id)
		var a := c + Vector2(-s * 0.7, s * 0.7)
		var b := c + Vector2(s * 0.4, -s * 0.4)
		ci.draw_line(a, b, Color(0.55, 0.38, 0.22), s * 0.16)
		match Items.tool_kind(id):
			Items.K_PICK:
				var pts := PackedVector2Array([c + Vector2(-s * 0.55, -s * 0.55), c + Vector2(s * 0.1, -s * 0.85), c + Vector2(s * 0.85, -s * 0.1), c + Vector2(s * 0.55, s * 0.55), c + Vector2(s * 0.45, -s * 0.15), c + Vector2(s * 0.15, -s * 0.45)])
				ci.draw_colored_polygon(pts, head)
			Items.K_AXE:
				ci.draw_colored_polygon(PackedVector2Array([b + Vector2(-s * 0.1, -s * 0.2), b + Vector2(s * 0.5, -s * 0.35), b + Vector2(s * 0.35, s * 0.3), b + Vector2(-s * 0.05, s * 0.1)]), head)
			Items.K_SHOVEL:
				ci.draw_circle(b + Vector2(s * 0.15, -s * 0.15), s * 0.32, head)
			Items.K_BLADE:
				ci.draw_line(c + Vector2(-s * 0.3, s * 0.3), c + Vector2(s * 0.85, -s * 0.85), head, s * 0.22)
				ci.draw_line(c + Vector2(-s * 0.55, s * 0.05), c + Vector2(-s * 0.05, s * 0.55), Color(0.35, 0.25, 0.15), s * 0.14)
			_:
				ci.draw_circle(b, s * 0.3, head)
				ci.draw_circle(b, s * 0.14, Color(1, 0.9, 0.5))
	else:
		var col := Items.item_color(id)
		match id:
			Items.STICK:
				ci.draw_line(c + Vector2(-s * 0.7, s * 0.7), c + Vector2(s * 0.7, -s * 0.7), col, s * 0.18)
			Items.CUP, Items.CUP_WATER, Items.HERB_TEA:
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(-s * 0.55, -s * 0.5), c + Vector2(s * 0.55, -s * 0.5), c + Vector2(s * 0.4, s * 0.75), c + Vector2(-s * 0.4, s * 0.75)]), Color(0.7, 0.52, 0.32))
				if id != Items.CUP:
					ci.draw_rect(Rect2(c + Vector2(-s * 0.48, -s * 0.48), Vector2(s * 0.96, s * 0.25)), col)
			Items.IRON_INGOT:
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(-s * 0.7, s * 0.4), c + Vector2(s * 0.7, s * 0.4), c + Vector2(s * 0.45, -s * 0.3), c + Vector2(-s * 0.45, -s * 0.3)]), col)
			Items.RAW_MEAT, Items.COOKED_MEAT:
				ci.draw_circle(c + Vector2(-s * 0.15, -s * 0.15), s * 0.55, col)
				ci.draw_line(c + Vector2(s * 0.2, s * 0.2), c + Vector2(s * 0.75, s * 0.75), Color(0.95, 0.92, 0.85), s * 0.18)
			Items.DUSKBERRY:
				for o in [Vector2(-0.3, 0.1), Vector2(0.3, 0.1), Vector2(0, -0.35), Vector2(0, 0.45)]:
					ci.draw_circle(c + o * s, s * 0.3, col)
			Items.GLIMMER:
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(0, -s * 0.9), c + Vector2(s * 0.45, 0), c + Vector2(0, s * 0.9), c + Vector2(-s * 0.45, 0)]), col)
			Items.FLINT:
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(-s * 0.6, s * 0.3), c + Vector2(-s * 0.1, -s * 0.7), c + Vector2(s * 0.6, -s * 0.2), c + Vector2(s * 0.3, s * 0.6)]), col)
			Items.RAW_FISH, Items.COOKED_FISH:
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(-s * 0.7, 0), c + Vector2(-s * 0.1, -s * 0.38), c + Vector2(s * 0.45, -s * 0.1), c + Vector2(s * 0.45, s * 0.1), c + Vector2(-s * 0.1, s * 0.38)]), col)
				ci.draw_colored_polygon(PackedVector2Array([c + Vector2(s * 0.4, 0), c + Vector2(s * 0.8, -s * 0.35), c + Vector2(s * 0.8, s * 0.35)]), col.darkened(0.2))
				ci.draw_circle(c + Vector2(-s * 0.4, -s * 0.07), s * 0.06, Color(0.05, 0.05, 0.05))
			Items.SEALED_RATION:
				ci.draw_rect(Rect2(c + Vector2(-s * 0.45, -s * 0.6), Vector2(s * 0.9, s * 1.2)), col)
				ci.draw_rect(Rect2(c + Vector2(-s * 0.45, -s * 0.2), Vector2(s * 0.9, s * 0.4)), Color(0.8, 0.3, 0.2))
				ci.draw_rect(Rect2(c + Vector2(-s * 0.45, -s * 0.6), Vector2(s * 0.9, s * 0.1)), col.lightened(0.3))
			Items.ANCIENT_COIN:
				ci.draw_circle(c, s * 0.6, col.darkened(0.25))
				ci.draw_circle(c, s * 0.5, col)
				ci.draw_rect(Rect2(c - Vector2(s * 0.12, s * 0.25), Vector2(s * 0.24, s * 0.5)), col.darkened(0.3))
			Items.PEARL:
				ci.draw_circle(c, s * 0.48, col.darkened(0.12))
				ci.draw_circle(c + Vector2(-s * 0.04, -s * 0.04), s * 0.42, col)
				ci.draw_circle(c + Vector2(-s * 0.18, -s * 0.18), s * 0.12, Color(1, 1, 1))
			Items.FIBER:
				for i in 3:
					ci.draw_line(c + Vector2(-s * 0.5 + i * s * 0.4, s * 0.8), c + Vector2(-s * 0.2 + i * s * 0.2, -s * 0.8), col, s * 0.1)
			_:
				ci.draw_circle(c, s * 0.6, col)
				ci.draw_circle(c + Vector2(-s * 0.2, -s * 0.2), s * 0.15, col.lightened(0.4))
	var font := ThemeDB.fallback_font
	if count > 1:
		var fs := int(maxf(12.0, r.size.x * 0.36))
		var txt := str(count)
		var tp := r.end + Vector2(-font.get_string_size(txt, HORIZONTAL_ALIGNMENT_LEFT, -1, fs).x + 4, 4)
		ci.draw_string_outline(font, tp, txt, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, 5, Color(0, 0, 0, 0.9))
		ci.draw_string(font, tp, txt, HORIZONTAL_ALIGNMENT_LEFT, -1, fs, Color.WHITE)
	if maxd > 0 and dur >= 0 and dur < maxd:
		var f := float(dur) / maxd
		var br := Rect2(Vector2(r.position.x, r.end.y + 2), Vector2(r.size.x, 4))
		ci.draw_rect(br, Color(0, 0, 0, 0.7))
		ci.draw_rect(Rect2(br.position, Vector2(br.size.x * f, 4)), Color(1 - f, f, 0.2))
