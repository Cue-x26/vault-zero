package com.flame26.vaultzero.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object AppRadius {
    val xsDp: Dp = 4.dp
    val smDp: Dp = 8.dp
    val mdDp: Dp = 12.dp
    val cardDp: Dp = 16.dp
    val dialogDp: Dp = 24.dp
    val sheetDp: Dp = 28.dp
    val pillDp: Dp = 999.dp

    val xs = RoundedCornerShape(xsDp)
    val sm = RoundedCornerShape(smDp)
    val md = RoundedCornerShape(mdDp)
    val card = RoundedCornerShape(cardDp)
    val dialog = RoundedCornerShape(dialogDp)
    val sheetTop = RoundedCornerShape(topStart = sheetDp, topEnd = sheetDp)
    val pill = RoundedCornerShape(pillDp)

    val shapeXs = xs
    val shapeSm = sm
    val shapeMd = md
    val shapeCard = card
    val shapeDialog = dialog
    val shapeSheetTop = sheetTop
    val shapePill = pill
}
