package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch

/**
 * 轻量按压反馈：按下时在元素范围内叠一层「变深」遮罩，松手或取消立即恢复。
 * 用 IndicationNodeFactory + DrawModifierNode 实现：不创建 Compose 子作用域、动画器、RenderNode 图层，
 * 只在按下/松开时让该元素重绘一次，因此不会破坏 120Hz 滚动帧率。
 */
@Stable
class WePressIndication(
    private val color: Color,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        WePressIndicationNode(interactionSource, color)

    override fun equals(other: Any?): Boolean = other is WePressIndication && other.color == color

    override fun hashCode(): Int = color.hashCode()
}

private class WePressIndicationNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
) : Modifier.Node(), DrawModifierNode {
    private var pressed = false
    private var activePresses = 0

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        activePresses += 1
                        if (!pressed) {
                            pressed = true
                            invalidateDraw()
                        }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        activePresses = (activePresses - 1).coerceAtLeast(0)
                        if (activePresses == 0 && pressed) {
                            pressed = false
                            invalidateDraw()
                        }
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (pressed) drawRect(color = color)
    }
}
