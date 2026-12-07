package dev.segually.websim.data

import androidx.compose.ui.graphics.Color

/** Placeholder content. Everything except sign-in is mock data for now. */
data class MockProject(
    val id: String,
    val title: String,
    val handle: String,
    val views: String,
    val likes: String?,
    val top: Color,
    val bottom: Color,
)

object MockData {
    val featured = listOf(
        MockProject("f1", "Numberblocks Playground", "websim", "528k", "1.1k", Color(0xFFCFEAFB), Color(0xFFBBDDF5)),
        MockProject("f2", "Stickman VS. Cursor", "faultyarrow", "121k", "877", Color(0xFF3F8BE8), Color(0xFF8FC96B)),
        MockProject("f3", "Orb Defense", "kotsoft", "88k", "540", Color(0xFF16351F), Color(0xFF0B1A10)),
        MockProject("f4", "Dot Matrix", "pixeler", "64k", "402", Color(0xFF0B0B10), Color(0xFF1B1B2A)),
        MockProject("f5", "Rhythm Lab", "synthfox", "47k", "311", Color(0xFF3B1D6B), Color(0xFF1A0B33)),
        MockProject("f6", "Pocket Racer", "turbo", "39k", "265", Color(0xFFFFB347), Color(0xFFE5653A)),
        MockProject("f7", "Night Garden", "moss", "22k", "190", Color(0xFF123B34), Color(0xFF071A17)),
    )

    val grid = listOf(
        MockProject("g1", "Comment Wall", "trey6383", "19k", "185", Color(0xFF14183A), Color(0xFF0A0C20)),
        MockProject("g2", "3D Letters", "nova", "2", null, Color(0xFF0A0A0A), Color(0xFF1E1E1E)),
        MockProject("g3", "Formula Maker", "mixlab", "1.1k", "48", Color(0xFF6A3FE0), Color(0xFF3AA0FF)),
        MockProject("g4", "Symbol Band", "rockstar", "11k", "164", Color(0xFFF2F2F2), Color(0xFFD9D9D9)),
        MockProject("g5", "Golf Simulator", "fairway", "148", "3", Color(0xFFEDEDED), Color(0xFFCFCFCF)),
        MockProject("g6", "Lecture Sounds", "soundboard", "4.0k", "132", Color(0xFF2B2B2B), Color(0xFF181818)),
        MockProject("g7", "Country Playground", "geo", "581", "15", Color(0xFF28365C), Color(0xFF111A33)),
        MockProject("g8", "Cloud Painter", "skye", "3.8k", "194", Color(0xFFFF8A65), Color(0xFFAB47BC)),
        MockProject("g9", "Tower Climb", "vertigo", "12k", "123", Color(0xFF87C777), Color(0xFF3F7A3A)),
        MockProject("g10", "Duck Story", "quack", "8.4k", "96", Color(0xFFFFFFFF), Color(0xFFEFEFEF)),
        MockProject("g11", "Desktop OS", "winlike", "52k", "3.2k", Color(0xFF2F6FE0), Color(0xFF4DA3FF)),
        MockProject("g12", "Metal Mix", "tonehead", "6.1k", "77", Color(0xFF3A3A3A), Color(0xFF0F0F0F)),
    )
}
