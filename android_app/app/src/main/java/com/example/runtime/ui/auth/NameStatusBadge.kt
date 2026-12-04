package com.example.runtime.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.runtime.R

private val AvailableGreen = Color(0xFF22A55B)
private val TakenRed = Color(0xFFE5484D)

@Composable
fun NameStatusBadge(status: NameStatus) {
    when (status) {
        NameStatus.Idle -> Unit
        NameStatus.Checking -> CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        NameStatus.Available -> StatusCircle(AvailableGreen, R.drawable.ic_check, stringResource(R.string.name_available))
        NameStatus.Taken -> StatusCircle(TakenRed, R.drawable.ic_close, stringResource(R.string.name_taken))
    }
}

@Composable
private fun StatusCircle(color: Color, icon: Int, description: String) {
    Box(
        modifier = Modifier.size(22.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}
