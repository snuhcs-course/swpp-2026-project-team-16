package com.example.runtime.ui.route

import android.content.Context
import android.content.Intent

fun Context.shareLink(title: String, url: String, chooserTitle: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "$title\n$url")
    }
    startActivity(Intent.createChooser(intent, chooserTitle))
}
