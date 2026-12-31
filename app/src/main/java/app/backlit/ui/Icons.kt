package app.backlit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.backlit.data.Library
import app.backlit.data.Phone
import app.backlit.data.Settings
import java.io.File

/** One outline set: 24 grid, 1.75 stroke, round ends. */
object Icons {
    val Home = icon("Home", "M4 11l8-7 8 7v7.500a1.500 1.500 0 0 1-1.500 1.500h-13A1.500 1.500 0 0 1 4 18.500zM10 20v-6h4v6")
    val Pen = icon("Pen", "M5 19l.8-3.800L16 5l3 3L8.800 18.200z")
    val Play = icon("Play", "M7 5l12 7-12 7z")
    val Library = icon("Library", "M5 4v16M10 4v16M14 5l5 15")
    val Diary = icon("Diary", "M7 5h10a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3zM4 10h16M8 3v4M16 3v4")
    val Calendar = icon("Calendar", "M7 5h10a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3zM4 10h16M8 3v4M16 3v4")
    val CalendarAdd = icon("CalendarAdd", "M20 11V8a3 3 0 0 0-3-3H7a3 3 0 0 0-3 3v9a3 3 0 0 0 3 3h5M4 10h16M8 3v4M16 3v4M18 14.500v6M15 17.500h6")
    val Add = icon("Add", "M12 5v14M5 12h14")
    val Minus = icon("Minus", "M5 12h14")
    val Back = icon("Back", "M14 6l-6 6 6 6M8 12h12")
    val More = icon("More", "M12 5.500v.01M12 12v.01M12 18.500v.01", 3f)
    val Previous = icon("Previous", "M14 6l-6 6 6 6")
    val Photo = icon("Photo", "M6.500 5h11A2.500 2.500 0 0 1 20 7.500v9a2.500 2.500 0 0 1-2.500 2.500h-11A2.500 2.500 0 0 1 4 16.500v-9A2.500 2.500 0 0 1 6.500 5zM4.500 17l4.500-4.500 3.500 3.500 2.500-2.500 4.500 4.500M14.500 9.500h.01")
    val Shuffle = icon("Shuffle", "M4 7h3.500l8 10H20M4 17h3.500l2.500-3.200M13 10.200L15.500 7H20M17.500 4.500L20 7l-2.500 2.500M17.500 14.500L20 17l-2.500 2.500")
    val Next = icon("Next", "M10 6l6 6-6 6")
    val Down = icon("Down", "M7 10l5 5 5-5")
    val Search = icon("Search", "M11 5a6 6 0 1 0 0 12 6 6 0 0 0 0-12zM15.500 15.500L20 20")
    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Check = icon("Check", "M5 12.500l4.500 4.500L19 7.500")
    val Sort = icon("Sort", "M5 7h14M5 12h9M5 17h5")
    val Settings = icon(
        "Settings",
        "M10.33 5.30L10.67 3.10L13.33 3.10L13.67 5.30L15.55 6.09L17.35 4.77L19.23 6.65L17.91 8.45L18.70 10.33L20.90 10.67L20.90 13.33L18.70 13.67L17.91 15.55L19.23 17.35L17.35 19.23L15.55 17.91L13.67 18.70L13.33 20.90L10.67 20.90L10.33 18.70L8.45 17.91L6.65 19.23L4.77 17.35L6.09 15.55L5.30 13.67L3.10 13.33L3.10 10.67L5.30 10.33L6.09 8.45L4.77 6.65L6.65 4.77L8.45 6.09zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    )

    val Eye = icon("Eye", "M3 12c2.500-4 5.500-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6zM12 9.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z")
    val Tidy = icon("Tidy", "M4 7h16M4 12h8M4 17h7M14.500 15.500l2.500 2.500 4-4.500")
    val Undo = icon("Undo", "M8 5L4 9l4 4M4 9h10.500a5 5 0 0 1 0 10H11")
    val Info = icon("Info", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 11.500V16M12 8v.01")
    val Trash = icon("Trash", "M5 7h14M9 7V4.500h6V7M7 7l1 12.500h8L17 7")
    val Moon = icon("Moon", "M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z")
    val Sun = icon("Sun", "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 3v2M12 19v2M3 12h2M19 12h2M5.600 5.600L7 7M17 17l1.400 1.400M18.400 5.600L17 7M7 17l-1.400 1.400")
    val Bell = icon("Bell", "M6 16h12l-1.500-2.500V10a4.500 4.500 0 0 0-9 0v3.500zM10.500 19h3")
    val Share = icon("Share", "M12 15V4M8 8l4-4 4 4M5 13v6h14v-6")

    val Flag = icon("Flag", "M6 21V4M6 5h11l-2.500 4 2.500 4H6")
    val Box = icon("Box", "M4 5h16v4H4zM5.500 9v10h13V9M10 13h4")
    /** Leads out of the app, to a page in the browser. */
    val Out = icon("Out", "M7 17L17 7M9 7h8v8")
    val Clock = icon("Clock", "M3.500 12a8.500 8.500 0 1 0 17 0 8.500 8.500 0 1 0-17 0zM12 7.500V12l3 2")
    val Computer = icon("Computer", "M5 5h14a1.500 1.500 0 0 1 1.500 1.500v8A1.500 1.500 0 0 1 19 16H5a1.500 1.500 0 0 1-1.500-1.500v-8A1.500 1.500 0 0 1 5 5zM9 20h6M12 16v4")
    val Disc = icon("Disc", "M3.500 12a8.500 8.500 0 1 0 17 0 8.500 8.500 0 1 0-17 0zM9.800 12a2.200 2.200 0 1 0 4.400 0 2.200 2.200 0 1 0-4.400 0z")
    val Cloud = icon("Cloud", "M7 17a4 4 0 0 1-.500-8 5.500 5.500 0 0 1 10.600 1A3.600 3.600 0 0 1 17 17M12 11v8M9 16.500l3 3 3-3")
    val Pass = icon("Pass", "M6 6h12a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM4 10h16M8 14h4")
    val Phone = icon("Phone", "M9.200 3h5.600A2.200 2.200 0 0 1 17 5.200v13.600a2.200 2.200 0 0 1-2.200 2.200H9.200A2.200 2.200 0 0 1 7 18.800V5.200A2.200 2.200 0 0 1 9.200 3zM11 18h2")
    val Pad = icon("Pad", "M7.500 7.500h9a4.500 4.500 0 0 1 4.400 5.400l-.700 3.300a2.300 2.300 0 0 1-4 1L14.500 15h-5l-1.700 2.200a2.300 2.300 0 0 1-4-1l-.700-3.300A4.500 4.500 0 0 1 7.500 7.500zM8 10v3M6.500 11.500h3")
    val File = icon("File", "M6 3.500h8l4 4v13H6zM14 3.500v4h4")
    val Swap = icon("Swap", "M4 9h14l-4-4M20 15H6l4 4")
    val Timer = icon("Timer", "M4.500 13.500a7.500 7.500 0 1 0 15 0 7.500 7.500 0 1 0-15 0zM12 13.500V9.500M9.500 3h5M18 6.500l1.200-1.200")
    val Pause = icon("Pause", "M9 6v12M15 6v12")
    val Barcode = icon("Barcode", "M4 6v12M8 6v12M11.500 6v12M15 6v12M20 6v12")
    val Grip = icon("Grip", "M5 9.500h14M5 14.500h14")
    val Person = icon("Person", "M8 8a4 4 0 1 0 8 0 4 4 0 1 0-8 0M4.500 20c.700-4 3.700-6 7.500-6s6.800 2 7.500 6")
    val Star = icon("Star", "M12 4.500l2.300 4.800 5.200.700-3.800 3.600.900 5.200-4.600-2.500-4.600 2.500.900-5.200L4.500 10l5.200-.700z")
    val People = icon("People", "M5.500 8a3.500 3.500 0 1 0 7 0 3.500 3.500 0 1 0-7 0M3 19c0-3.300 2.700-5 6-5s6 1.700 6 5M16 5a3.500 3.500 0 0 1 0 6.500M17.500 14.400c2 .600 3.500 2.100 3.500 4.600")

    val Heart = icon("Heart", "M12 19.500S4.500 15 4.500 9.500a4 4 0 0 1 7.500-1.900 4 4 0 0 1 7.500 1.900C19.500 15 12 19.500 12 19.500z")
    val HeartFull = icon("HeartFull", "M12 19.500S4.500 15 4.500 9.500a4 4 0 0 1 7.500-1.900 4 4 0 0 1 7.500 1.900C19.500 15 12 19.500 12 19.500z", fill = true)
    val Save = icon("Save", "M7.500 4.500h9A1.500 1.500 0 0 1 18 6v13.500l-6-4.500-6 4.500V6a1.500 1.500 0 0 1 1.500-1.500z")
    val SaveFull = icon("SaveFull", "M7.500 4.500h9A1.500 1.500 0 0 1 18 6v13.500l-6-4.500-6 4.500V6a1.500 1.500 0 0 1 1.500-1.500z", fill = true)
    val Send = icon("Send", "M12 19V5M6 11l6-6 6 6")
    val Talk = icon("Talk", "M6.500 5h11A2.500 2.500 0 0 1 20 7.500v6a2.500 2.500 0 0 1-2.500 2.500H11l-4 3.500V16h-.500A2.500 2.500 0 0 1 4 13.500v-6A2.500 2.500 0 0 1 6.500 5z")
    val Globe = icon("Globe", "M3.500 12a8.500 8.500 0 1 0 17 0 8.500 8.500 0 1 0-17 0M3.500 12h17M12 3.500c5 5 5 12 0 17M12 3.500c-5 5-5 12 0 17")
    val Lock = icon("Lock", "M7.500 10.500h9A2.500 2.500 0 0 1 19 13v4.500a2.500 2.500 0 0 1-2.500 2.500h-9A2.500 2.500 0 0 1 5 17.500V13a2.500 2.500 0 0 1 2.500-2.500zM8 10.500V8a4 4 0 0 1 8 0v2.500")
    val PersonAdd = icon("PersonAdd", "M6 8.500a3.500 3.500 0 1 0 7 0 3.500 3.500 0 1 0-7 0M3.500 19.500c.600-3.600 2.900-5.500 6-5.500s5.400 1.900 6 5.500M18.500 7.500v6M15.500 10.500h6")
    val Link = icon("Link", "M10 14a4 4 0 0 0 5.700 0l3-3A4 4 0 0 0 13 5.300l-1 1M14 10a4 4 0 0 0-5.700 0l-3 3A4 4 0 0 0 11 18.700l1-1")

    /** Bluesky's own mark, from Simple Icons, which anyone may use freely (CC0). */
    val Butterfly = ImageVector.Builder("Butterfly", 22.dp, 22.dp, 24f, 24f).addPath(addPathNodes("M5.202 2.857C7.954 4.922 10.913 9.110 12 11.358c1.087-2.247 4.046-6.436 6.798-8.501C20.783 1.366 24 .213 24 3.883c0 .732-.42 6.156-.667 7.037-.856 3.061-3.978 3.842-6.755 3.370 4.854.826 6.089 3.562 3.422 6.299-5.065 5.196-7.280-1.304-7.847-2.970-.104-.305-.152-.448-.153-.327 0-.121-.05.022-.153.327-.568 1.666-2.782 8.166-7.847 2.970-2.667-2.737-1.432-5.473 3.422-6.300-2.777.473-5.899-.308-6.755-3.369C.42 10.040 0 4.615 0 3.883c0-3.670 3.217-2.517 5.202-1.026z"), fill = SolidColor(Color.Black)).build()

    private fun icon(name: String, path: String, width: Float = 1.75f, fill: Boolean = false) =
        ImageVector.Builder(name, 22.dp, 22.dp, 24f, 24f).addPath(
            pathData = addPathNodes(path),
            fill = if (fill) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
