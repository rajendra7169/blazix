package com.blazify.video.ui.blocks

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blazify.video.ui.resources.Res
import com.blazify.video.ui.resources.app_blazbuds
import com.blazify.video.ui.resources.app_fitevo
import com.blazify.video.ui.resources.blazify_logo
import com.blazify.video.ui.theme.Blazix
import com.blazify.video.ui.theme.BlazixShapes
import androidx.compose.material3.Text
import org.jetbrains.compose.resources.DrawableResource

/** One of the developer's other apps: its picture, its name, what it does and where its repository is. */
private class OtherApp(val name: String, val line: String, val icon: DrawableResource, val url: String)

private val OTHER_APPS = listOf(
    OtherApp("Blazify", "Music streaming with a look you can make your own", Res.drawable.blazify_logo, "https://github.com/rajendra7169/blazify"),
    OtherApp("Blazbuds", "Control your wireless earbuds", Res.drawable.app_blazbuds, "https://github.com/rajendra7169/blazbuds"),
    OtherApp("Fitevo", "Fitness, food and workouts with AI", Res.drawable.app_fitevo, "https://github.com/rajendra7169/fitevo"),
)

/** The developer's other apps, three tiles side by side, each opening its repository. */
@Composable
fun DeveloperApps() {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("More apps by the developer", style = Blazix.type.label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OTHER_APPS.forEach { app ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(BlazixShapes.card)
                        .background(Blazix.colors.surface)
                        .clickable { runCatching { uri.openUri(app.url) } }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(painterResource(app.icon), null, Modifier.size(48.dp).clip(BlazixShapes.card), contentScale = ContentScale.Crop)
                    Spacer(Modifier.height(6.dp))
                    Text(app.name, style = Blazix.type.title.copy(fontSize = Blazix.type.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(app.line, style = Blazix.type.caption, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
