package app.thraize.nori.core.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType

/**
 * The app's confirmation dialog, dressed like the rest of the UI: serif title, soft 28dp corners,
 * hairline edge and the same button type as everywhere else. [destructive] tints the confirm action.
 */
@Composable
fun NoriDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    cancel: String = "Cancel",
) {
    val c = Nori.colors
    val shape = RoundedCornerShape(28.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, c.hairline, shape),
        shape = shape,
        containerColor = c.surface,
        tonalElevation = 0.dp,
        title = { Text(title, style = NoriType.sectionTitle, color = c.ink) },
        text = { Text(body, style = NoriType.body, color = c.inkSoft) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, style = NoriType.button, color = if (destructive) c.statusCancelled else c.accent)
            }
        },
        dismissButton = if (cancel.isBlank()) null else ({
            TextButton(onClick = onDismiss) { Text(cancel, style = NoriType.button, color = c.inkSoft) }
        }),
    )
}
