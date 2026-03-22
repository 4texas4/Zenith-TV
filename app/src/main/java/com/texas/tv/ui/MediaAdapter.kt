package com.texas.tv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.recyclerview.widget.RecyclerView
import com.texas.tv.R
import com.texas.tv.model.MediaItem
import java.net.URL

class MediaAdapter(
    private val items: List<MediaItem>,
    private val onSelect: (MediaItem) -> Unit
) : RecyclerView.Adapter<MediaAdapter.CardVH>() {

    inner class CardVH(view: View) : RecyclerView.ViewHolder(view) {
        // cardRoot is the inner FrameLayout that actually scales
        val cardRoot: View    = view.findViewById(R.id.cardRoot)
        val poster: ImageView = view.findViewById(R.id.cardPoster)
        val title: TextView   = view.findViewById(R.id.cardTitle)
        val badge: TextView   = view.findViewById(R.id.cardBadge)
        val focusRing: View   = view.findViewById(R.id.cardFocusRing)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardVH {
        // The outer FrameLayout (with padding) is the item view — it never scales.
        // Only cardRoot scales, so clipping is impossible.
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_media_card, parent, false)
        return CardVH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: CardVH, position: Int) {
        val item = items[position]
        holder.title.text = item.title

        // Blue-tinted badges
        if (item.isMovie) {
            holder.badge.text = "MOVIE"
            holder.badge.setBackgroundColor(0xCC1A6EFF.toInt())
        } else {
            holder.badge.text = "TV"
            holder.badge.setBackgroundColor(0xCC0A4ACC.toInt())
        }

        holder.poster.setImageResource(R.drawable.placeholder)
        if (item.posterUrl.isNotEmpty()) {
            loadImage(item.posterUrl) { bmp -> roundBitmap(holder, bmp) }
        }

        // Click / enter on the outer wrapper
        holder.itemView.setOnClickListener { onSelect(item) }
        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
                onSelect(item); true
            } else false
        }

        // Focus: scale the INNER cardRoot, not the outer wrapper
        // The outer wrapper's padding absorbs the scale so nothing clips
        holder.itemView.setOnFocusChangeListener { _, hasFocus ->
            holder.focusRing.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
            holder.cardRoot.animate()
                .scaleX(if (hasFocus) 1.10f else 1f)
                .scaleY(if (hasFocus) 1.10f else 1f)
                .translationZ(if (hasFocus) 16f else 0f)
                .setDuration(180).start()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun loadImage(url: String, callback: (Bitmap) -> Unit) {
        Thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(url).openStream())
                if (bmp != null) mainHandler.post { callback(bmp) }
            } catch (_: Exception) {}
        }.start()
    }

    // Rounds a bitmap to match the card's 8dp corner radius
    private fun roundBitmap(holder: CardVH, bmp: Bitmap) {
        val res = holder.poster.context.resources
        val rounded = RoundedBitmapDrawableFactory.create(res, bmp)
        rounded.cornerRadius = res.displayMetrics.density * 8f
        holder.poster.setImageDrawable(rounded)
    }
}
