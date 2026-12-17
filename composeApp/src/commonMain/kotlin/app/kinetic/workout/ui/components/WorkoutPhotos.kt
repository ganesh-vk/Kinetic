package app.kinetic.workout.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.MAX_WORKOUT_PHOTOS
import app.kinetic.workout.ui.platform.rememberImageBitmap
import app.kinetic.workout.ui.platform.rememberPhotoPicker
import app.kinetic.workout.ui.platform.PHOTO_THUMBNAIL_EDGE

@Composable
fun WorkoutPhotos(
    photos: List<String>,
    enabled: Boolean,
    onChanged: (List<String>) -> Unit,
    onPickerError: () -> Unit = {},
) {
    var preview by remember { mutableStateOf<String?>(null) }
    val pick = rememberPhotoPicker(relativeReferences = true, onError = onPickerError, onPhotosSelected = { selected ->
        onChanged((photos + selected).distinct().take(MAX_WORKOUT_PHOTOS))
    })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Photos", style = MaterialTheme.typography.titleSmall)
            if (photos.size < MAX_WORKOUT_PHOTOS) TextButton(enabled = enabled, onClick = pick) { Text("Add photos") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.forEachIndexed { index, reference ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(shape = RoundedCornerShape(12.dp), modifier = Modifier.size(96.dp).clickable { preview = reference },
                        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        val bitmap = rememberImageBitmap(reference, maxEdge = PHOTO_THUMBNAIL_EDGE)
                        if (bitmap != null) Image(bitmap, "Workout photo ${index + 1}", contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()) else Box(contentAlignment = Alignment.Center) { Text("Photo unavailable") }
                    }
                    TextButton(enabled = enabled, onClick = { onChanged(photos.filterNot { it == reference }) },
                        modifier = Modifier.semantics { contentDescription = "Remove workout photo ${index + 1}" }) { Text("Remove") }
                }
            }
        }
    }
    preview?.let { reference ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("Workout photo") }, text = {
            val bitmap = rememberImageBitmap(reference)
            if (bitmap != null) Image(bitmap, "Workout photo", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) else Text("Photo unavailable")
        }, confirmButton = { TextButton(onClick = { preview = null }) { Text("Close") } })
    }
}
