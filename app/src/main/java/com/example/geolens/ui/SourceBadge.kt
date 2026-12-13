package com.example.geolens.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.Source

@Composable
fun SourceBadge(source: Source, modifier: Modifier = Modifier) {
    Text(source.fieldLabel, modifier = modifier.padding(vertical = 4.dp),
        color = if (source == Source.MOCK) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge)
}
