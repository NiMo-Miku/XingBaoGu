package com.xingbaogu.core.ui.gallery

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.ui.theme.BuiltInThemes

@Preview(name = "智性天文 · 暗色", widthDp = 390, heightDp = 860, showBackground = true, backgroundColor = 0xFF090D18)
@Composable
private fun IntellectualPreview() {
    ThemePreview(BuiltInThemes.Intellectual, Modifier.padding(8.dp), animated = false)
}

@Preview(name = "浪漫天文 · 浅色", widthDp = 390, heightDp = 860, showBackground = true, backgroundColor = 0xFFFBF6F4)
@Composable
private fun RomanticPreview() {
    ThemePreview(BuiltInThemes.Romantic, Modifier.padding(8.dp), animated = false)
}
