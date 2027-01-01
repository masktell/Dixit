package app.dixit.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Dessins de l'application, sur une grille de 24. */
object DixitIcons {
    val Microphone = icon("M12,14a3,3 0 0 0 3,-3V5a3,3 0 0 0 -6,0v6a3,3 0 0 0 3,3zM17.3,11a5.3,5.3 0 0 1 -10.6,0H5a7,7 0 0 0 6,6.9V21h2v-3.1A7,7 0 0 0 19,11z")
    val Unplugged = icon("M7,2h2v5h6V2h2v5h1a1,1 0 0 1 1,1v4a7,7 0 0 1 -6,6.9V22h-2v-3.1A7,7 0 0 1 5,12V8a1,1 0 0 1 1,-1h1z")
    val Pencil = icon("M3,17.3V21h3.7L17.8,9.9l-3.7,-3.7zM20.7,7a1,1 0 0 0 0,-1.4l-2.3,-2.3a1,1 0 0 0 -1.4,0l-1.8,1.8l3.7,3.7z")
    val Warning = icon("M1,21h22L12,2zM13,18h-2v-2h2zM13,14h-2v-4h2z")
    val Settings = icon(
        "M19.4,13a7.5,7.5 0 0 0 0,-2l2.1,-1.6a0.5,0.5 0 0 0 0.1,-0.6l-2,-3.5a0.5,0.5 0 0 0 -0.6,-0.2l-2.5,1a7.3,7.3 0 0 0 -1.7,-1" +
            "l-0.4,-2.6a0.5,0.5 0 0 0 -0.5,-0.4h-4a0.5,0.5 0 0 0 -0.5,0.4L9.1,5.1a7.7,7.7 0 0 0 -1.7,1l-2.5,-1a0.5,0.5 0 0 0 -0.6,0.2" +
            "l-2,3.5a0.5,0.5 0 0 0 0.1,0.6L4.6,11a7.9,7.9 0 0 0 0,2l-2.1,1.6a0.5,0.5 0 0 0 -0.1,0.6l2,3.5a0.5,0.5 0 0 0 0.6,0.2l2.5,-1" +
            "a7.3,7.3 0 0 0 1.7,1l0.4,2.6a0.5,0.5 0 0 0 0.5,0.4h4a0.5,0.5 0 0 0 0.5,-0.4l0.4,-2.6a7.7,7.7 0 0 0 1.7,-1l2.5,1" +
            "a0.5,0.5 0 0 0 0.6,-0.2l2,-3.5a0.5,0.5 0 0 0 -0.1,-0.6zM12,15.5a3.5,3.5 0 1 1 0,-7a3.5,3.5 0 0 1 0,7z",
    )
    val Enter = icon("M19,6v5H6.8l3.6,-3.6L9,6l-6,6l6,6l1.4,-1.4L6.8,13H21V6z")
    val Back = icon("M20,11H7.8l5.6,-5.6L12,4l-8,8l8,8l1.4,-1.4L7.8,13H20z")

    val Mouse = icon("M12,2a7,7 0 0 0 -7,7v6a7,7 0 0 0 14,0V9a7,7 0 0 0 -7,-7zM11,4.1V10H7V9a5,5 0 0 1 4,-4.9zM17,10h-4V4.1A5,5 0 0 1 17,9zM12,20a5,5 0 0 1 -5,-5v-3h10v3a5,5 0 0 1 -5,5z")
    val Shortcuts = icon("M13,2L4,14h6l-1,8l9,-12h-6z")
    val Scroll = icon("M12,3l5,5h-3.5v8H17l-5,5l-5,-5h3.5V8H7z")

    val Snippets = icon("M6,2a2,2 0 0 0 -2,2v16a2,2 0 0 0 2,2h12a2,2 0 0 0 2,-2V8l-6,-6zM13,3.5L18.5,9H13zM7,12h10v2H7zM7,16h7v2H7z")
    val Add = icon("M11,5h2v6h6v2h-6v6h-2v-6H5v-2h6z")
    val More = icon("M12,4a2,2 0 1 0 0,4a2,2 0 0 0 0,-4zM12,10a2,2 0 1 0 0,4a2,2 0 0 0 0,-4zM12,16a2,2 0 1 0 0,4a2,2 0 0 0 0,-4z")

    val Stop = icon("M6,6h12v12H6z")
    val Next = icon("M9.4,18L8,16.6l4.6,-4.6L8,7.4L9.4,6l6,6z")
    val Check = icon("M9,16.2L4.8,12l-1.4,1.4L9,19L21,7l-1.4,-1.4z")
    val Open = icon("M19,19H5V5h7V3H5a2,2 0 0 0 -2,2v14a2,2 0 0 0 2,2h14a2,2 0 0 0 2,-2v-7h-2zM14,3v2h3.6l-9.8,9.8l1.4,1.4L19,6.4V10h2V3z")
    val Delete = icon("M6,19a2,2 0 0 0 2,2h8a2,2 0 0 0 2,-2V7H6zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14z")
    val Key = icon("M12.7,10a6,6 0 1 0 0,4H17v4h4v-4h2v-4zM7,14a2,2 0 1 1 0,-4a2,2 0 0 1 0,4z")
    val Keyboard = icon(
        "M20,5H4a2,2 0 0 0 -2,2v10a2,2 0 0 0 2,2h16a2,2 0 0 0 2,-2V7a2,2 0 0 0 -2,-2zM5,8h2v2H5zM8,8h2v2H8zM11,8h2v2h-2zM14,8h2v2h-2zM17,8h2v2h-2z" +
            "M5,11h2v2H5zM8,11h2v2H8zM11,11h2v2h-2zM14,11h2v2h-2zM17,11h2v2h-2zM8,15h8v2H8z",
    )
    val Chip = icon(
        "M9,3v2H7a2,2 0 0 0 -2,2v2H3v2h2v2H3v2h2v2a2,2 0 0 0 2,2h2v2h2v-2h2v2h2v-2h2a2,2 0 0 0 2,-2v-2h2v-2h-2v-2h2V9h-2V7a2,2 0 0 0 -2,-2h-2V3h-2v2h-2V3z" +
            "M7,7h10v10H7zM9,9h6v6H9z",
    )
    val Language = icon("M20,2H4a2,2 0 0 0 -2,2v18l4,-4h14a2,2 0 0 0 2,-2V4a2,2 0 0 0 -2,-2zM6,7h12v2H6zM6,11h8v2H6z")
    val Phone = icon("M17,1H7a2,2 0 0 0 -2,2v18a2,2 0 0 0 2,2h10a2,2 0 0 0 2,-2V3a2,2 0 0 0 -2,-2zM17,18H7V5h10z")
    val Heart = icon("M12,21.3l-1.5,-1.3C5.4,15.4 2,12.3 2,8.5C2,5.4 4.4,3 7.5,3c1.7,0 3.4,0.8 4.5,2.1C13.1,3.8 14.8,3 16.5,3C19.6,3 22,5.4 22,8.5c0,3.8 -3.4,6.9 -8.5,11.5z")
    val Help = icon(
        "M12,2a10,10 0 1 0 0,20a10,10 0 0 0 0,-20zM13,19h-2v-2h2zM15.1,11.3l-0.9,0.9C13.4,12.9 13,13.5 13,15h-2v-0.5c0,-1.1 0.4,-2.1 1.2,-2.8l1.2,-1.3" +
            "a2,2 0 1 0 -3.4,-1.4H8a4,4 0 1 1 7.1,2.3z",
    )

    private fun icon(path: String) = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(addPathNodes(path), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.White)).build()
}
