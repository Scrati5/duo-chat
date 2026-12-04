class_name UiKit
## Shared theme + small widget helpers. Warm parchment-and-ember palette.

const BG := Color(0.09, 0.08, 0.1, 0.92)
const PANEL := Color(0.16, 0.13, 0.13, 0.95)
const ACCENT := Color(0.95, 0.52, 0.2)
const TEXT := Color(0.96, 0.92, 0.84)
const MUTED := Color(0.7, 0.64, 0.58)

static var _theme: Theme

static func sb(c: Color, r := 14, border := 0, bc := Color.TRANSPARENT, pad := 10) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = c
	s.set_corner_radius_all(r)
	s.set_border_width_all(border)
	s.border_color = bc
	s.content_margin_left = pad
	s.content_margin_right = pad
	s.content_margin_top = pad * 0.6
	s.content_margin_bottom = pad * 0.6
	s.anti_aliasing = true
	return s

static func theme() -> Theme:
	if _theme:
		return _theme
	var t := Theme.new()
	t.default_font_size = 20
	t.set_color("font_color", "Label", TEXT)
	t.set_stylebox("panel", "PanelContainer", sb(PANEL, 18, 2, Color(0.45, 0.3, 0.2, 0.8), 16))
	t.set_stylebox("panel", "Panel", sb(PANEL, 18, 2, Color(0.45, 0.3, 0.2, 0.8), 16))
	for st in ["normal", "hover", "pressed", "disabled", "focus"]:
		var c := Color(0.32, 0.22, 0.17)
		match st:
			"hover": c = Color(0.42, 0.28, 0.2)
			"pressed": c = ACCENT.darkened(0.2)
			"disabled": c = Color(0.22, 0.2, 0.2)
			"focus": c = Color(0.32, 0.22, 0.17)
		var s := sb(c, 12, 2 if st != "focus" else 0, Color(0.6, 0.4, 0.25, 0.6), 14)
		if st == "focus":
			s.draw_center = false
		t.set_stylebox(st, "Button", s)
	t.set_color("font_color", "Button", TEXT)
	t.set_color("font_disabled_color", "Button", Color(0.55, 0.5, 0.48))
	t.set_color("font_pressed_color", "Button", Color.WHITE)
	t.set_color("font_hover_color", "Button", Color.WHITE)
	t.set_stylebox("slider", "HSlider", sb(Color(0.3, 0.25, 0.22), 6, 0, Color.TRANSPARENT, 4))
	t.set_stylebox("grabber_area", "HSlider", sb(ACCENT, 6, 0, Color.TRANSPARENT, 4))
	t.set_stylebox("grabber_area_highlight", "HSlider", sb(ACCENT.lightened(0.2), 6, 0, Color.TRANSPARENT, 4))
	t.set_constant("separation", "VBoxContainer", 8)
	t.set_constant("separation", "HBoxContainer", 8)
	t.set_stylebox("panel", "TabContainer", sb(PANEL, 14, 0, Color.TRANSPARENT, 10))
	_theme = t
	return t

static func label(text: String, size := 20, color := TEXT) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", color)
	return l

static func button(text: String, cb: Callable, min_w := 0.0, size := 22) -> Button:
	var b := Button.new()
	b.text = text
	b.add_theme_font_size_override("font_size", size)
	b.custom_minimum_size = Vector2(min_w, 54)
	b.pressed.connect(cb)
	b.focus_mode = Control.FOCUS_NONE
	return b

static func center_panel(parent: Control, size: Vector2) -> PanelContainer:
	var p := PanelContainer.new()
	p.custom_minimum_size = size
	p.set_anchors_preset(Control.PRESET_CENTER)
	p.position = -size * 0.5
	parent.add_child(p)
	return p
