package ir.hamrah.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object Space { val page = 20.dp; val gap = 12.dp }
@Composable
fun HamrahTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(primary = Color(0xFF77DBCB))
            else lightColorScheme(primary = Color(0xFF006B60)),
        typography = Typography(), shapes = Shapes(), content = content
    )
}
