package ru.tamada.app.vision

/** A rectangle in pixels of the analysed frame. */
data class PixelBox(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * The bundled face model is a selfie model: it looks at a 128×128 picture and misses anyone across a table.
 * Shown only the head of each person the object detector has found, the same model sees them.
 */
object FaceSearch {

    /** The square where the head of a person should be: the top of the box, a little wider than the shoulders. */
    fun headArea(person: PixelBox, frameWidth: Int, frameHeight: Int): PixelBox? {
        val side = minOf((person.width * 1.1f).toInt(), person.height)
        val left = (person.left + person.width / 2 - side / 2).coerceAtLeast(0)
        val top = (person.top - (side * 0.08f).toInt()).coerceAtLeast(0)
        val width = minOf(side, frameWidth - left)
        val height = minOf(side, frameHeight - top)
        return if (width >= MIN_SIDE && height >= MIN_SIDE) PixelBox(left, top, width, height) else null
    }

    /** Neighbours' boxes overlap, so one face can be found twice. */
    fun countDistinct(faces: List<PixelBox>): Int {
        val kept = mutableListOf<PixelBox>()
        faces.forEach { face -> if (kept.none { sameFace(it, face) }) kept += face }
        return kept.size
    }

    private fun sameFace(a: PixelBox, b: PixelBox): Boolean {
        val dx = (a.left + a.width / 2f) - (b.left + b.width / 2f)
        val dy = (a.top + a.height / 2f) - (b.top + b.height / 2f)
        val near = minOf(a.width, b.width) * 0.5f
        return dx * dx + dy * dy < near * near
    }

    /**
     * A hand lifted towards the face, measured in the person's own size: a fixed share of the frame
     * counted everyone far from the camera who simply held a glass at the chest.
     * All values are vertical positions, 0 at the top of the frame.
     */
    fun isHandRaised(noseY: Float, shoulderY: Float, wristY: Float): Boolean {
        val neck = shoulderY - noseY
        return neck > 0f && wristY < shoulderY - neck * 0.3f
    }

    private const val MIN_SIDE = 24
}
