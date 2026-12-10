package org.strawberryfoundations.wear.reply.room.entities

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import org.strawberryfoundations.wear.reply.R


@Serializable
enum class ExerciseGroup {
    UPPER_BODY,
    LEGS,
    CARDIO,
    OTHER
}

fun getExerciseGroupEmoji(group: ExerciseGroup): String = when (group) {
    ExerciseGroup.UPPER_BODY -> "💪"
    ExerciseGroup.LEGS -> "🦵"
    ExerciseGroup.CARDIO -> "🏃"
    ExerciseGroup.OTHER -> "🧩"
}

@Composable
fun getExerciseGroupStringResource(group: ExerciseGroup): String = when (group) {
    ExerciseGroup.UPPER_BODY -> stringResource(R.string.upper_body)
    ExerciseGroup.LEGS -> stringResource(R.string.legs)
    ExerciseGroup.CARDIO -> stringResource(R.string.cardio)
    ExerciseGroup.OTHER -> stringResource(R.string.other)
}

@Serializable
@Entity(
    tableName = "trainings",
    indices = [
        Index(value = ["name"]),
        Index(value = ["group"])
    ]
)
data class Exercise(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,

    val name: String,
    @ColumnInfo(name = "alt_name") val altName: String? = null,
    val weight: Double? = null,
    @ColumnInfo(name = "weight_unit") val weightUnit: String = "kg",
    val note: String = "",
    @ColumnInfo(name = "group") val group: ExerciseGroup = ExerciseGroup.OTHER,
    val color: String = "",

    // metadata
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at") val updatedAt: Long? = null,
    val archived: Boolean = false
)

fun formatWeightValue(weight: Double): String {
    val scaled = kotlin.math.round(weight * 1000.0).toLong()
    if (scaled == 0L) return "0"
    if (scaled % 1000L == 0L) return (scaled / 1000L).toString()
    return java.math.BigDecimal.valueOf(scaled, 3)
        .stripTrailingZeros()
        .toPlainString()
}

fun formatWeight(weight: Double?, unit: String = "kg", fallback: String = "–"): String {
    if (weight == null) return fallback
    val safeUnit = unit.ifBlank { "kg" }
    return "${formatWeightValue(weight)} $safeUnit"
}