package org.handtop.desktop.music

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.handtop.desktop.R
import org.handtop.desktop.ui.Palette
import org.handtop.desktop.ui.choices
import org.handtop.desktop.ui.dialogBuilder
import org.handtop.desktop.ui.dpi
import org.handtop.desktop.ui.selectableBackground
import org.handtop.desktop.ui.selectionMark
import org.handtop.desktop.ui.showDialog

/**
 * The player's settings: all music, or only the chosen folders (a tree of the folders with music;
 * a chosen folder takes everything inside it, folders added there later included).
 */
object FolderPicker {

    /** [chosen] null = all music; [onDone] gets the new choice. */
    fun show(context: Context, roots: List<FolderNode>, chosen: Set<String>?, onDone: (Set<String>?) -> Unit) {
        var mode = if (chosen == null) ALL else CHOSEN
        val picked = chosen.orEmpty().toMutableSet()
        // The chosen folders are in sight: their parents start open.
        val expanded = HashSet<String>()
        for (path in picked) {
            var parent = path.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                expanded += parent
                parent = parent.substringBeforeLast('/', "")
            }
        }

        val modeHolder = FrameLayout(context)
        val tree = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun implied(path: String) = picked.any { path != it && path.startsWith("$it/") }

        lateinit var buildTree: () -> Unit

        fun row(node: FolderNode, depth: Int): View = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dpi(4 + depth * 20), 0, context.dpi(8), 0)
            val byParent = implied(node.path)
            val on = node.path in picked || byParent
            val active = mode == CHOSEN && !byParent
            addView(TextView(context).apply {
                text = when {
                    node.folders.isEmpty() -> ""
                    node.path in expanded -> "▾"
                    else -> "▸"
                }
                textSize = 16f
                setTextColor(Palette.TEXT_DIM)
                gravity = Gravity.CENTER
                if (node.folders.isNotEmpty()) {
                    background = context.selectableBackground(borderless = true)
                    setOnClickListener {
                        if (!expanded.add(node.path)) expanded -= node.path
                        buildTree()
                    }
                }
            }, LinearLayout.LayoutParams(context.dpi(32), context.dpi(40)))
            addView(ImageView(context).apply { setImageDrawable(context.selectionMark(on)) },
                LinearLayout.LayoutParams(context.dpi(20), context.dpi(20)).apply { marginEnd = context.dpi(10) })
            addView(TextView(context).apply {
                text = node.name
                textSize = 14f
                setTextColor(Palette.TEXT)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MIDDLE
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = MusicLabels.tracks(context, node.count)
                textSize = 12f
                setTextColor(Palette.TEXT_DIM)
                setPadding(context.dpi(8), 0, 0, 0)
            })
            alpha = if (active || (mode == CHOSEN && byParent)) 1f else 0.5f
            if (active) {
                background = context.selectableBackground()
                setOnClickListener {
                    if (!picked.remove(node.path)) {
                        // The folder takes everything inside: its own choices inside are not needed.
                        picked.removeAll { it.startsWith(node.path + "/") }
                        picked += node.path
                    }
                    buildTree()
                }
            }
        }

        buildTree = {
            tree.removeAllViews()
            fun add(node: FolderNode, depth: Int) {
                tree.addView(row(node, depth), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dpi(40)))
                if (node.path in expanded) node.folders.forEach { add(it, depth + 1) }
            }
            roots.forEach { add(it, 0) }
        }

        lateinit var buildMode: () -> Unit
        buildMode = {
            modeHolder.removeAllViews()
            modeHolder.addView(context.choices(
                listOf(context.getString(R.string.music_folders_all), context.getString(R.string.music_folders_chosen)),
                null,
                mode,
            ) { choice ->
                mode = choice
                buildMode()
                buildTree()
            })
        }
        buildMode()
        buildTree()

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dpi(20), context.dpi(8), context.dpi(20), 0)
            addView(modeHolder)
            addView(TextView(context).apply {
                text = context.getString(R.string.music_folders)
                textSize = 13f
                setTextColor(Palette.TEXT_DIM)
                setPadding(0, context.dpi(14), 0, context.dpi(4))
            })
            val height = minOf(context.dpi(320), (context.resources.displayMetrics.heightPixels * 0.45f).toInt())
            addView(ScrollView(context).apply { addView(tree) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height))
        }
        showDialog(
            context.dialogBuilder()
                .setTitle(R.string.music_settings)
                .setView(column)
                .setPositiveButton(android.R.string.ok) { _, _ -> onDone(if (mode == ALL) null else picked.toSet()) }
                .setNegativeButton(android.R.string.cancel, null),
        )
    }

    private const val ALL = 0
    private const val CHOSEN = 1
}
