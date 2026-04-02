package com.plush.sharkvideo

import android.net.Uri

data class VideoItem(
    val id: Long,
    val name: String,
    val duration: Int,
    val size: Int,
    val uri: Uri
)