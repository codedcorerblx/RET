package com.rbxevents.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.rbxevents.tracker.BuildConfig
import com.rbxevents.tracker.Repo

/** True in the Lite edition until the user opts in to images (they cost data). */
@Composable
fun imagesOff(): Boolean {
    val s by Repo.settings.collectAsState()
    return BuildConfig.LITE && !s.loadImages
}

/** Every picture in the app goes through here, so Lite can swap them for plain blocks. */
@Composable
fun RImage(model: Any?, contentDescription: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    if (imagesOff()) Box(modifier.background(Rbx.Card))
    else AsyncImage(model = model, contentDescription = contentDescription, modifier = modifier, contentScale = contentScale)
}
