package com.qingning.impression.content

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.math.Vector3
import com.qingning.impression.R
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomePage() {
    Column(
        modifier = Modifier.padding(horizontal = 32.dp),
    ) {
        Text(
            modifier = Modifier.size(671.dp, 96.dp).padding(vertical = 32.dp),
            text = stringResource(R.string.homepage_title),
            style = PicoTheme.typography.displaySmall,
            fontSize = 28.sp
        )
        Text(
            modifier = Modifier.size(816.dp, 52.dp),
            text = stringResource(R.string.homepage_body_definition),
            fontWeight = FontWeight(600),
            fontSize = 20.sp,
            color = Color(0x80000000)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    modifier =
                        Modifier.size(400.dp, 309.dp)
                            .background(
                                color = Color.White.copy(0.2f),
                                shape = RoundedCornerShape(8.dp)
                            ),
                    painter = painterResource(id = R.drawable.sci_fi_box),
                    contentDescription = "A sci-fi metal box",
                    contentScale = ContentScale.None
                )
                Text(
                    modifier = Modifier.size(400.dp, 20.dp),
                    text = stringResource(R.string.homepage_body_use_case_1),
                    style = PicoTheme.typography.bodyLarge,
                    fontSize = 16.sp,
                    color = Color(0x80000000)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SpatialView(
                    modifier =
                        Modifier.size(400.dp, 309.dp)
                            .background(
                                color = Color.White.copy(0.2f),
                                shape = RoundedCornerShape(8.dp)
                            ),
                    initial = { content, _ ->
                        // You can replace the model in Spatial Editor using its built-in assets
                        // library or with your own custom model.
                        val bundle =
                            withContext(Dispatchers.IO) {
                                AssetBundle.load("asset://editor-asset.bundle")
                            }
                        val model = Entity.loadSuspend(modelName = "MyScene", bundle = bundle)
                        // Close the bundle when finished loading.
                        bundle.close()
                        model.components[TransformComponent::class.java]?.apply {
                            setPosition(Vector3(0f, 0f, -0.2f))
                            scaleBy(0.75f)
                        }
                        content.addEntity(model)
                    }
                )
                Text(
                    modifier = Modifier.size(400.dp, 20.dp),
                    text = stringResource(R.string.homepage_body_use_case_2),
                    style = PicoTheme.typography.bodyLarge,
                    fontSize = 16.sp,
                    color = Color(0x80000000)
                )
            }
        }
    }
}