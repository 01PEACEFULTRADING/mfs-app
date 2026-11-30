package com.mallepu.peacefultrading

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** The "More" menu as a modern bottom sheet: featured buttons on top, then a grid of round icon tiles. */
object MoreSheet {
    data class Tile(val emoji: String, val label: String, val tint: String, val action: () -> Unit)
    data class Featured(val emoji: String, val title: String, val sub: String, val bg: String, val fg: String, val action: () -> Unit)

    fun show(c: Context, title: String, featured: List<Featured>, sections: List<Pair<String, List<Tile>>>) {
        val d = BottomSheetDialog(c)
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()
        fun round(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(r).toFloat(); if (stroke > 0) setStroke(dp(stroke), strokeColor)
        }

        val root = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(24)) }
        // drag handle
        root.addView(View(c).apply { background = round(Color.parseColor("#D5DEE5"), 3) },
            LinearLayout.LayoutParams(dp(40), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) })
        root.addView(TextView(c).apply {
            text = title; textSize = 17f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(c, R.color.brand_deep))
        })
        root.addView(TextView(c).apply {
            text = c.getString(R.string.legal_name); textSize = 11.5f
            setTextColor(ContextCompat.getColor(c, R.color.muted)); setPadding(0, 0, 0, dp(10))
        })

        featured.forEach { f ->
            val row = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = round(Color.parseColor(f.bg), 16)
                elevation = dp(2).toFloat()
                isClickable = true; isFocusable = true
                setOnClickListener { d.dismiss(); f.action() }
            }
            row.addView(TextView(c).apply {
                text = f.emoji; textSize = 22f; gravity = Gravity.CENTER
                background = round(Color.argb(46, 255, 255, 255), 22)
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
            val tx = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            tx.addView(TextView(c).apply { text = f.title; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.parseColor(f.fg)) })
            tx.addView(TextView(c).apply { text = f.sub; textSize = 12f; setTextColor(Color.parseColor(f.fg)); alpha = 0.85f })
            row.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(c).apply { text = "›"; textSize = 26f; setTextColor(Color.parseColor(f.fg)) })
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }

        sections.forEach { (head, tiles) ->
            root.addView(TextView(c).apply {
                text = head.uppercase(); textSize = 11.5f; letterSpacing = 0.08f; setTypeface(typeface, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(c, R.color.brand)); setPadding(dp(2), dp(10), 0, dp(6))
            })
            val grid = GridLayout(c).apply { columnCount = 4 }
            tiles.forEach { t ->
                val cell = LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(2), dp(6), dp(2), dp(8))
                    isClickable = true; isFocusable = true
                    val out = TypedValue(); c.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
                    foreground = ContextCompat.getDrawable(c, out.resourceId)
                    setOnClickListener { d.dismiss(); t.action() }
                }
                val tint = Color.parseColor(t.tint)
                cell.addView(TextView(c).apply {
                    text = t.emoji; textSize = 22f; gravity = Gravity.CENTER
                    background = round(Color.argb(34, Color.red(tint), Color.green(tint), Color.blue(tint)), 18, 1,
                        Color.argb(70, Color.red(tint), Color.green(tint), Color.blue(tint)))
                }, LinearLayout.LayoutParams(dp(54), dp(54)))
                cell.addView(TextView(c).apply {
                    text = t.label; textSize = 11.5f; gravity = Gravity.CENTER; maxLines = 2
                    setTextColor(ContextCompat.getColor(c, R.color.ink)); setPadding(0, dp(5), 0, 0)
                })
                grid.addView(cell, GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)
                ).apply { width = 0 })
            }
            root.addView(grid, LinearLayout.LayoutParams(-1, -2))
        }

        val scroll = ScrollView(c).apply { addView(root) }
        d.setContentView(scroll)
        d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        d.behavior.skipCollapsed = true
        d.show()
    }
}
