package app.homeflix.tv.feature.detail

internal object DetailScrollPolicy {
    private const val PIVOT_FRACTION = 0.3f

    fun scrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
        edgeMargin: Float,
    ): Float {
        val inside = offset >= edgeMargin && offset + size <= containerSize - edgeMargin
        return if (inside) 0f else offset - containerSize * PIVOT_FRACTION
    }
}
