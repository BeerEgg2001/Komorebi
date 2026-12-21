package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

/**
 * 数字キー [number] に割り当てる放送局を選ぶダイアログ。
 *
 * 一覧は**その放送波のすべての放送局**を出す。テレビの「チャンネル設定」も
 * 放送波の中であれば任意の局を任意の番号へ割り当てられるため、
 * 同じリモコン番号の局だけに絞ると、できることが本物より狭くなる。
 */
@Composable
fun ChannelNumberAssignDialog(
    number: Int,
    candidates: List<Channel>,
    /** 一覧に放送波を併記するか。放送波を問わず1組だけ持つ設定のときに使う。 */
    showChannelType: Boolean = false,
    assignedChannelId: String?,
    onAssign: (Channel) -> Unit,
    onClearAssignment: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KomorebiTheme.colors
    val firstRequester = remember { FocusRequester() }
    LaunchedEffect(number) { firstRequester.safeRequestFocus("ChannelNumberAssignDialog") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = colors.surface),
            modifier = Modifier.width(640.dp)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = String.format(AppStrings.CH_ASSIGN_PICK_TITLE, number),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )

                if (candidates.isEmpty()) {
                    Text(
                        text = AppStrings.CH_ASSIGN_NO_CHANNEL,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    // 先頭は「既定に戻す」。割り当てを解除する手段を一覧の中に置く。
                    item {
                        SettingItem(
                            AppStrings.CH_ASSIGN_PICK_DEFAULT,
                            if (assignedChannelId == null) "選択中" else "",
                            Icons.Default.RestartAlt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstRequester)
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    right = FocusRequester.Cancel
                                    up = FocusRequester.Cancel
                                },
                            onClick = onClearAssignment
                        )
                    }

                    items(candidates, key = { it.displayChannelId }) { channel ->
                        val label = if (showChannelType) {
                            "[${describeChannelType(channel.type)}] ${channel.channelNumber} ${channel.name}"
                        } else {
                            "${channel.channelNumber} ${channel.name}"
                        }
                        SettingItem(
                            label,
                            if (channel.displayChannelId == assignedChannelId) "選択中" else "",
                            Icons.Default.Tv,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    right = FocusRequester.Cancel
                                },
                            onClick = { onAssign(channel) }
                        )
                    }
                }

                Text(
                    text = AppStrings.KEY_BINDING_DIALOG_HINT,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}
