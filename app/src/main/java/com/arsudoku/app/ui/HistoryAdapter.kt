package com.arsudoku.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.arsudoku.app.R
import com.arsudoku.app.data.PuzzleRecord

class HistoryAdapter(
    private val onOpen: (PuzzleRecord) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.VH>() {

    private var items: List<PuzzleRecord> = emptyList()

    fun submitList(newItems: List<PuzzleRecord>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_puzzle_history, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.miniGrid.setDigits(item.previewDigits)
        holder.date.text = item.timestamp
        holder.title.text = item.title
        holder.badgeText.setText(if (item.solved) R.string.solved_badge else R.string.unsolved_badge)
        holder.badgeIcon.alpha = if (item.solved) 1f else 0.35f

        PressEffects.applyTactilePress(holder.itemView, 0.97f) { onOpen(item) }
        PressEffects.applyTactilePress(holder.playButton, 0.88f) { onOpen(item) }
    }

    override fun getItemCount(): Int = items.size

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val miniGrid: MiniGridView = itemView.findViewById(R.id.itemMiniGrid)
        val date: TextView = itemView.findViewById(R.id.itemDate)
        val title: TextView = itemView.findViewById(R.id.itemTitle)
        val badgeIcon: ImageView = itemView.findViewById(R.id.itemBadgeIcon)
        val badgeText: TextView = itemView.findViewById(R.id.itemBadgeText)
        val playButton: ImageButton = itemView.findViewById(R.id.itemPlayButton)
    }
}
