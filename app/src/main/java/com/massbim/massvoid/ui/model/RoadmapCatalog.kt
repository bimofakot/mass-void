package com.massbim.massvoid.ui.model

import androidx.compose.ui.graphics.vector.ImageVector

enum class ModuleArea {
    EXPLORE,
    TRASH,
}

data class UpcomingModuleSpec(
    val id: String,
    val title: String,
    val summary: String,
    val details: String,
    val targetVersion: String,
    val area: ModuleArea,
    val icon: ImageVector,
)

object RoadmapCatalog {
    val exploreModules: List<UpcomingModuleSpec> = emptyList()

    val trashModules: List<UpcomingModuleSpec> = emptyList()
}
