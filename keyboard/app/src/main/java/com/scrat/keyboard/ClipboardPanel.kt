package com.scrat.keyboard

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

/** Clipboard history kept on the phone only. Sensitive clips (passwords) are skipped. */
class ClipStore(private val prefs: Prefs) {
    class Clip(val text: String, val time: Long, val pinned: Boolean)

    fun all(): List<Clip> = try {
        val a = JSONArray(prefs.sp.getString("clips", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Clip(it.getString("t"), it.getLong("ts"), it.optBoolean("p")) }
    } catch (e: Exception) { emptyList() }

    private fun save(l: List<Clip>) {
        val a = JSONArray()
        for (c in l) a.put(JSONObject().put("t", c.text).put("ts", c.time).put("p", c.pinned))
        prefs.sp.edit().putString("clips", a.toString()).apply()
    }

    fun add(text: String) {
        if (text.isBlank()) return
        val t = text.take(5000)
        val l = all().filter { it.text != t }.toMutableList()
        l.add(0, Clip(t, System.currentTimeMillis(), all().any { it.text == t && it.pinned }))
        val pinned = l.filter { it.pinned }
        save(pinned + l.filter { !it.pinned }.take(30))
    }

    fun remove(c: Clip) = save(all().filter { it.text != c.text })
    fun togglePin(c: Clip) = save(all().map { if (it.text == c.text) Clip(it.text, it.time, !it.pinned) else it })
    fun clearUnpinned() = save(all().filter { it.pinned })

    fun latest(): Clip? = all().maxByOrNull { it.time }

    companion object {
        fun readPrimary(cm: ClipboardManager): String? {
            val clip = cm.primaryClip ?: return null
            val d = clip.description
            if (Build.VERSION.SDK_INT >= 33 && d?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return null
            if (clip.itemCount == 0) return null
            return clip.getItemAt(0).text?.toString()
        }
    }
}

@SuppressLint("ViewConstructor")
class ClipboardPanel(
    ctx: Context, private val store: ClipStore, private val theme: KbTheme,
    private val onPaste: (String) -> Unit, private val onBack: () -> Unit,
) : LinearLayout(ctx) {
    private val dp = resources.displayMetrics.density
    private val list = RecyclerView(ctx)
    private val empty = TextView(ctx)
    private var clips = listOf<ClipStore.Clip>()

    init {
        orientation = VERTICAL
        setBackgroundColor(theme.bg)
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(IconButton(ctx, Icons.BACK) { onBack() }.apply { color = theme.text; pressedColor = theme.keyPressed },
            LayoutParams((48 * dp).toInt(), -1))
        head.addView(TextView(ctx).apply {
            text = "Clipboard"; setTextColor(theme.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Typeface.DEFAULT_BOLD
        }, LayoutParams(0, -2, 1f))
        head.addView(TextView(ctx).apply {
            text = "Clear"; setTextColor(theme.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0); gravity = Gravity.CENTER
            setOnClickListener { store.clearUnpinned(); refresh() }
        }, LayoutParams(-2, -1))
        addView(head, LayoutParams(-1, (46 * dp).toInt()))

        empty.apply {
            text = "Copied text shows up here.\nTap a clip to paste it, long-press to pin or delete.\nPasswords copied from password managers are skipped."
            setTextColor(theme.subText); gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        addView(empty, LayoutParams(-1, -2).apply { topMargin = (24 * dp).toInt() })

        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = Adapter()
        addView(list, LayoutParams(-1, 0, 1f))
        refresh()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun refresh() {
        clips = store.all()
        empty.visibility = if (clips.isEmpty()) View.VISIBLE else View.GONE
        list.adapter?.notifyDataSetChanged()
    }

    private fun menu(anchor: View, c: ClipStore.Clip) {
        val pm = android.widget.PopupMenu(context, anchor)
        pm.menu.add(0, 1, 0, if (c.pinned) "Unpin" else "Pin")
        pm.menu.add(0, 2, 1, "Delete")
        pm.setOnMenuItemClickListener {
            if (it.itemId == 1) store.togglePin(c) else store.remove(c)
            refresh(); true
        }
        pm.show()
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = clips.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val tv = TextView(parent.context).apply {
                setTextColor(theme.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply {
                    setMargins((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
                }
            }
            return object : RecyclerView.ViewHolder(tv) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val c = clips[position]
            val tv = holder.itemView as TextView
            tv.text = (if (c.pinned) "📌 " else "") + c.text
            tv.background = GradientDrawable().apply { setColor(theme.key); cornerRadius = 10 * dp }
            tv.setOnClickListener { onPaste(c.text) }
            tv.setOnLongClickListener { menu(it, c); true }
        }
    }
}
