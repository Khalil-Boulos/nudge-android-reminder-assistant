package com.nudge.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PhonelinkErase
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SmokeFree
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

/** Icons the user can pick. They are stored by key, so the drawings can change without touching any data. */
object IconCatalog {

    data class Choice(val key: String, val label: String, val vector: ImageVector)

    val categories = listOf(
        Choice("person", "Person", Icons.Rounded.Person),
        Choice("school", "School", Icons.Rounded.School),
        Choice("work", "Work", Icons.Rounded.Work),
        Choice("heart", "Heart", Icons.Rounded.Favorite),
        Choice("tag", "Tag", Icons.Rounded.LocalOffer),
        Choice("home", "Home", Icons.Rounded.Home),
        Choice("cart", "Shopping", Icons.Rounded.ShoppingCart),
        Choice("money", "Money", Icons.Rounded.Payments),
        Choice("people", "People", Icons.Rounded.Groups),
        Choice("car", "Car", Icons.Rounded.DirectionsCar),
        Choice("plane", "Travel", Icons.Rounded.Flight),
        Choice("pet", "Pet", Icons.Rounded.Pets),
        Choice("food", "Food", Icons.Rounded.Restaurant),
        Choice("gift", "Gift", Icons.Rounded.CardGiftcard),
        Choice("music", "Music", Icons.Rounded.MusicNote),
        Choice("build", "Repairs", Icons.Rounded.Build),
        Choice("plant", "Plants", Icons.Rounded.LocalFlorist),
        Choice("star", "Star", Icons.Rounded.Star),
    )

    val habits = listOf(
        Choice("check", "Check", Icons.Rounded.CheckCircle),
        Choice("water", "Water", Icons.Rounded.LocalDrink),
        Choice("fitness", "Workout", Icons.Rounded.FitnessCenter),
        Choice("run", "Run", Icons.AutoMirrored.Rounded.DirectionsRun),
        Choice("walk", "Walk", Icons.AutoMirrored.Rounded.DirectionsWalk),
        Choice("bike", "Bike", Icons.AutoMirrored.Rounded.DirectionsBike),
        Choice("book", "Read", Icons.AutoMirrored.Rounded.MenuBook),
        Choice("write", "Write", Icons.Rounded.Edit),
        Choice("meditate", "Meditate", Icons.Rounded.SelfImprovement),
        Choice("sleep", "Sleep", Icons.Rounded.Bedtime),
        Choice("pill", "Medicine", Icons.Rounded.Medication),
        Choice("food", "Eat well", Icons.Rounded.Restaurant),
        Choice("language", "Language", Icons.Rounded.Translate),
        Choice("code", "Code", Icons.Rounded.Code),
        Choice("music", "Music", Icons.Rounded.MusicNote),
        Choice("art", "Art", Icons.Rounded.Brush),
        Choice("breathe", "Breathe", Icons.Rounded.Air),
        Choice("care", "Self-care", Icons.Rounded.Spa),
        Choice("clean", "Tidy up", Icons.Rounded.CleaningServices),
        Choice("sun", "Outdoors", Icons.Rounded.WbSunny),
        Choice("call", "Stay in touch", Icons.Rounded.Call),
        Choice("screen", "Less screen", Icons.Rounded.PhonelinkErase),
        Choice("smoke", "No smoking", Icons.Rounded.SmokeFree),
        Choice("money", "Save money", Icons.Rounded.Payments),
    )

    private val byKey = (categories + habits).associateBy { it.key }

    fun vector(key: String): ImageVector = byKey[key]?.vector ?: Icons.Rounded.LocalOffer
}
