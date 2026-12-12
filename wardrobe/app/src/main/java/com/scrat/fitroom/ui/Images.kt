package com.scrat.fitroom.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.imaging.Cutout
import com.scrat.fitroom.render.LoadedGarment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Garment photos decoded once and shared by every screen. Missing photos (still syncing) load when they arrive. */
object GarmentImages {
    private val loaded = mutableStateMapOf<String, LoadedGarment>()
    private val pending = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun put(id: String, lg: LoadedGarment) { loaded[id] = lg }

    fun get(id: String): LoadedGarment? {
        loaded[id]?.let { return it }
        synchronized(pending) { if (!pending.add(id)) return null }
        scope.launch {
            try {
                val f = Store.imageFile(id)
                if (f.exists()) {
                    val bmp = BitmapFactory.decodeFile(f.absolutePath)
                    if (bmp != null) loaded[id] = LoadedGarment(bmp, Cutout.shapeOf(bmp))
                }
            } finally { synchronized(pending) { pending.remove(id) } }
        }
        return null
    }
}

/** Read inside a composable so it recomposes when new photos sync in. */
@Composable
fun rememberImagesVersion(): Int { val v by Store.images.collectAsState(); return v }
