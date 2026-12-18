package dev.zen.core.designsystem.component

/** Indexes drawn on a bookended stave. `-1` is the expandable middle chord. */
fun staveOrder(size: Int, expanded: Boolean): List<Int> {
    if (expanded || size <= 4) return (0 until size).toList()
    return listOf(0, 1, -1, size - 1)
}
