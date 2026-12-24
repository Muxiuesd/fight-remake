package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import ttk.muxiuesd.util.Util;

/**
 * 聊天历史滚动条的鼠标交互区域。
 * <p>只挂在聊天输入界面上，轨道位置、滑块外观和滚动逻辑都由 {@link ChatHudOverlay} 负责。
 * 本组件提供一个比3像素宽的滑块更大的命中区域，把按下和拖动转换为滚动偏移。
 * 真正的滚动条绘制由消息栏完成，不使用{@link UIComponent}自带的形状渲染。
 */
public class ChatScrollBar extends UIComponent {
    private final ChatHudOverlay chatHudOverlay;
    /** 按下位置到滑块底边的距离，拖动时保持这个距离，滑块不会跳到鼠标下面。 */
    private float grabOffsetY;

    public ChatScrollBar (ChatHudOverlay chatHudOverlay) {
        super(0f, 0f, chatHudOverlay.getScrollBarHitWidth(), 0f, new GridPoint2(1, 1));
        this.chatHudOverlay = chatHudOverlay;
        //由update按消息数量切换，HUD上没有本组件，滚动条也只属于聊天输入界面。
        this.setVisible(false);
        this.setEnabled(false);
    }

    @Override
    public void update (float delta) {
        boolean scrollBarVisible = this.chatHudOverlay.isScrollBarVisible();
        this.setVisible(scrollBarVisible);
        this.setEnabled(scrollBarVisible);
        if (!scrollBarVisible) return;

        this.setPosition(this.chatHudOverlay.getScrollBarHitX(), this.chatHudOverlay.getScrollBarTrackBottom());
        this.setSize(this.chatHudOverlay.getScrollBarHitWidth(), this.chatHudOverlay.getScrollBarTrackHeight());
    }

    @Override
    public boolean click (GridPoint2 interactPos, int button) {
        if (button != Input.Buttons.LEFT || !this.chatHudOverlay.isScrollBarVisible()) return true;

        float pointerY = Util.getMouseUIPosition().y;
        float thumbBottom = this.chatHudOverlay.getScrollBarThumbBottom();
        float thumbHeight = this.chatHudOverlay.getScrollBarThumbHeight();
        if (pointerY >= thumbBottom && pointerY <= thumbBottom + thumbHeight) {
            //按在滑块上：记下抓取位置，之后拖动保持相对位置。
            this.grabOffsetY = pointerY - thumbBottom;
        } else {
            //按在轨道空白处：立即把滑块中心移到鼠标处，并继续支持按住拖动。
            this.grabOffsetY = thumbHeight / 2f;
            this.chatHudOverlay.scrollToThumbBottom(pointerY - this.grabOffsetY);
        }
        return true;
    }

    @Override
    public void mouseDrag (float mouseX, float mouseY) {
        //即使拖出窄轨道也继续drag；UIScreen会一直把相对坐标发给本组件。
        //isClicked用于排除从其他组件开始按住、随后恰好经过滚动条区域的拖拽。
        if (!this.isClicked() || !this.chatHudOverlay.isScrollBarVisible()) return;
        float pointerY = this.getY() + mouseY;
        this.chatHudOverlay.scrollToThumbBottom(pointerY - this.grabOffsetY);
    }
}
