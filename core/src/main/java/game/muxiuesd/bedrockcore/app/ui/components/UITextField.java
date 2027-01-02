package game.muxiuesd.bedrockcore.app.ui.components;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.Vector2;
import game.muxiuesd.bedrockcore.app.ui.abs.UIComponent;
import game.muxiuesd.bedrockcore.font.FontHolder;
import game.muxiuesd.bedrockcore.util.ScissorUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.render.camera.GUICamera;
import ttk.muxiuesd.util.TextUtil;
import ttk.muxiuesd.util.Util;

/**
 * 文本框
 * <p>
 * 大部分逻辑由AI编写
 * */
public class UITextField extends UIComponent {
    /// 长按退格的重复节奏：首次删除后先等待，再按逐渐缩短的间隔连续删除
    private static final float BACKSPACE_INITIAL_REPEAT_DELAY = 0.4f;
    private static final float BACKSPACE_INITIAL_REPEAT_INTERVAL = 0.10f;
    private static final float BACKSPACE_REPEAT_INTERVAL_STEP = 0.01f;
    private static final float BACKSPACE_MIN_REPEAT_INTERVAL = 0.03f;

    /// 光标宽度及其相对文本起点的偏移，水平滚动时需要为完整的光标留出空间
    private static final float CURSOR_WIDTH = 2f;
    private static final float CURSOR_X_OFFSET = 0.5f;

    /// 超过最大字符数时，光标变红提醒的持续时间（秒）和颜色
    private static final float MAX_LENGTH_WARNING_DURATION = 0.3f;
    private static final Color MAX_LENGTH_WARNING_COLOR = new Color(1f, 0.2f, 0.2f, 1f);

    private StringBuilder textStringBuilder;//当前的文本构建者
    private int maxLength;                  //最大字符数
    private Text tipText;                   //提示文本；输入缓冲区本身保持为 String
    private FontHolder fontHolder;          //字体持有
    private float renderSize;               //字体实际显示大小，与 FontHolder 的栅格大小无关
    private Color textColor;                //输入文本字体的渲染颜色
    private Color tipTextColor;             //提示文本字体的渲染颜色

    /// 字体渲染的左右内边距（单位：米，相对于组件左下角）
    private float paddingLeft, paddingRight;

    /// 光标的一些属性
    private float cursorBlinkTime   = 0.5f; //闪烁周期（秒）
    private float cursorBlinkTimer  = 0f;
    private boolean cursorVisible   = true;
    private int cursorIndex         = 0;    //光标位置（0 ~ text.length()）

    private int selectionStart = -1;        //-1表示无选中，否则为起始索引（可小于/大于cursorIndex）

    /// 水平滚动偏移量：文本绘制起点向左偏移的距离（和渲染字体使用同一套像素单位）
    private float horizontalScrollOffset = 0f;

    /// 长按退格的状态，首字符由按键事件删除，后续由update按上面的节奏继续删除
    private boolean backspaceHeld = false;
    private boolean backspaceRepeating = false;
    private float backspaceRepeatTimer = 0f;
    private float backspaceRepeatInterval = BACKSPACE_INITIAL_REPEAT_INTERVAL;

    /// 距离结束红色光标提醒还剩多少秒，大于0表示正在提醒
    private float maxLengthWarningTimer = 0f;

    private NinePatch backgroundPatch;
    private NinePatch cursorPatch;


    public UITextField (float width, float height,
                        FontHolder fontHolder,
                        NinePatch backgroundPatch, NinePatch cursorPatch) {
        this(0, 0, width, height, fontHolder, backgroundPatch, cursorPatch);
    }
    public UITextField (float x, float y, float width, float height,
                        FontHolder fontHolder,
                        NinePatch backgroundPatch, NinePatch cursorPatch) {
        super(x, y, width, height, new GridPoint2((int) width, (int) height));

        this.fontHolder = fontHolder;
        this.renderSize = Fonts.MC_RENDER_SIZE;
        this.textStringBuilder = new StringBuilder();
        this.maxLength = 100;
        this.tipText = Text.ofText(Fight.ID("text_field_default_tip"));
        this.textColor = Color.WHITE;
        this.tipTextColor = Color.YELLOW;

        // 默认内边距（组件内文本区域）
        this.paddingLeft = 4f;
        this.paddingRight = 4f;

        this.backgroundPatch = backgroundPatch;
        this.cursorPatch = cursorPatch;
    }



    @Override
    public void update(float delta) {
        super.update(delta);
        if (this.maxLengthWarningTimer > 0f) {
            this.maxLengthWarningTimer = Math.max(0f, this.maxLengthWarningTimer - delta);
        }
        //被选中的状态下，文本框的光标闪烁
        if (isFocused() && isEnabled()) {
            //窗口失焦等情况可能会漏掉keyUp，此时以按键轮询得到的实际状态为准
            if (this.backspaceHeld && !Gdx.input.isKeyPressed(Input.Keys.BACKSPACE)) {
                this.resetBackspaceRepeat();
            }
            this.updateBackspaceRepeat(delta);
            this.cursorBlinkTimer += delta;
            if (this.cursorBlinkTimer >= this.cursorBlinkTime) {
                this.cursorBlinkTimer = 0;
                this.cursorVisible = !this.cursorVisible;
            }
        } else {
            this.cursorVisible = false;
            this.maxLengthWarningTimer = 0f;
            this.resetBackspaceRepeat();
        }
    }

    /**
     * 推进长按退格的连续删除。
     * <p>
     * 初次删除之后的等待时间由 {@link #BACKSPACE_INITIAL_REPEAT_DELAY} 控制，随后每删除一次，
     * 下一次的间隔就缩短 {@link #BACKSPACE_REPEAT_INTERVAL_STEP}，最短为
     * {@link #BACKSPACE_MIN_REPEAT_INTERVAL}。
     * @param delta 帧更新时间（秒）
     */
    private void updateBackspaceRepeat (float delta) {
        if (!this.backspaceHeld) return;

        this.backspaceRepeatTimer += delta;
        if (!this.backspaceRepeating) {
            if (this.backspaceRepeatTimer < BACKSPACE_INITIAL_REPEAT_DELAY) return;
            this.backspaceRepeatTimer -= BACKSPACE_INITIAL_REPEAT_DELAY;
            this.backspaceRepeating = true;
        }

        while (this.backspaceRepeatTimer >= this.backspaceRepeatInterval) {
            this.backspaceRepeatTimer -= this.backspaceRepeatInterval;
            if (!this.deleteBackward()) {
                this.resetBackspaceRepeat();
                return;
            }
            this.maxLengthWarningTimer = 0f;
            this.backspaceRepeatInterval = Math.max(
                BACKSPACE_MIN_REPEAT_INTERVAL,
                this.backspaceRepeatInterval - BACKSPACE_REPEAT_INTERVAL_STEP
            );
        }
    }

    /** 结束长按退格状态，恢复到下一次按下时的初始节奏 */
    private void resetBackspaceRepeat () {
        this.backspaceHeld = false;
        this.backspaceRepeating = false;
        this.backspaceRepeatTimer = 0f;
        this.backspaceRepeatInterval = BACKSPACE_INITIAL_REPEAT_INTERVAL;
    }

    /**
     * 删除光标前的一个字符（存在选区时删除选区）。
     * @return 是否实际删除了内容
     */
    private boolean deleteBackward () {
        if (this.selectionStart != -1 && this.selectionStart != this.cursorIndex) {
            this.deleteSelection();
            return true;
        }
        if (this.cursorIndex > 0) {
            this.textStringBuilder.deleteCharAt(this.cursorIndex - 1);
            this.cursorIndex--;
            return true;
        }
        return false;
    }

    /**
     * 文本框UI组件的核心渲染方法
     * */
    @Override
    public void draw(Batch batch, UIPanel parent) {
        if (!isVisible()) return;

        float x = getX(parent);
        float y = getY(parent);
        NinePatch background = this.getBackgroundPatch();
        boolean hasBackground = background != null;
        /// 绘制背景
        if (hasBackground) {
            background.draw(batch, x, y, getWidth(), getHeight());
        }

        /// 文本的绘制
        //最终显示出来的文本以及颜色
        String displayText = this.textStringBuilder.toString();
        Color displayColor = this.textColor;
        if (this.textStringBuilder.isEmpty()) {
            displayText = this.tipText.getString();
            displayColor = this.tipTextColor;
        }

        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.renderSize)) {
            float renderHeight = font.measureColoredHeight(displayText);
            float renderX = x + this.paddingLeft;   //基于左边
            float renderBaseline = y + renderHeight + 1f;
            //如果有背景贴图要渲染，就让字体渲染的起始高度再往上偏移一个背景的下边界高度
            if (hasBackground) renderBaseline += background.getPadBottom();

            //让光标始终位于可视区域内：输入末尾超出显示范围时，文本会跟着光标向左滚动
            this.updateHorizontalScroll(font);
            float scrolledRenderX = renderX - this.horizontalScrollOffset;

            //裁剪字体渲染避免超出区域
            ScissorUtil.beginScissor(
                batch, GUICamera.INSTANCE.getCamera(),
                x + this.paddingLeft, y,
                getWidth() - this.paddingLeft - this.paddingRight, getHeight()
            );

            font.drawColored(batch, displayText, scrolledRenderX, renderBaseline, displayColor);


            /// 绘制光标（仅聚焦且可见）
            boolean maxLengthWarning = this.maxLengthWarningTimer > 0f;
            if (isFocused() && (this.cursorVisible || maxLengthWarning)) {
                float cursorX = renderX + this.getTextWidthBeforeIndex(this.cursorIndex, font)
                    - this.horizontalScrollOffset + CURSOR_X_OFFSET;
                float cursorY = hasBackground ? y + background.getPadBottom() : y;
                float height  = renderHeight + 2f;

                if (maxLengthWarning) {
                    //临时把批次染成红色来绘制光标，绘制完成后必须还原公共批次的状态
                    Color batchColor = batch.getColor();
                    float previousR = batchColor.r;
                    float previousG = batchColor.g;
                    float previousB = batchColor.b;
                    float previousA = batchColor.a;
                    batch.setColor(MAX_LENGTH_WARNING_COLOR);
                    this.cursorPatch.draw(batch, cursorX, cursorY, CURSOR_WIDTH, height);
                    batch.setColor(previousR, previousG, previousB, previousA);
                } else {
                    this.cursorPatch.draw(batch, cursorX, cursorY, CURSOR_WIDTH, height);
                }
            }

            //结束裁剪
            ScissorUtil.endScissor(batch);
        }
    }

    /**
     * 根据光标位置调整水平滚动偏移，保证光标所在位置处于文本框的可视范围内。
     * <p>
     * @param font 当前按实际显示大小设置好的字体作用域
     */
    private void updateHorizontalScroll (TextUtil.FontScope font) {
        if (this.textStringBuilder.isEmpty()) {
            this.horizontalScrollOffset = 0f;
            return;
        }

        float visibleWidth = this.getVisibleTextWidth();
        float textWidth = font.measureColored(this.textStringBuilder.toString());
        float maxScrollOffset = Math.max(0f, textWidth - visibleWidth);
        if (maxScrollOffset <= 0f) {
            this.horizontalScrollOffset = 0f;
            return;
        }

        float cursorWidth = this.getTextWidthBeforeIndex(this.cursorIndex, font);
        if (cursorWidth - this.horizontalScrollOffset > visibleWidth) {
            //光标在可视区域右侧，向右滚动到能够完整显示光标
            this.horizontalScrollOffset = cursorWidth - visibleWidth;
        } else if (cursorWidth < this.horizontalScrollOffset) {
            //光标在可视区域左侧，向左滚动到能够完整显示光标
            this.horizontalScrollOffset = cursorWidth;
        }
        this.horizontalScrollOffset = Math.max(0f, Math.min(this.horizontalScrollOffset, maxScrollOffset));
    }

    /**
     * 获取文本区域中可用于放置文本和光标的宽度。
     * <p>
     * 已经扣除左右内边距，并为光标宽度及光标相对文字的横向偏移留出余量。
     */
    private float getVisibleTextWidth () {
        return Math.max(0f, getWidth() - this.paddingLeft - this.paddingRight
            - CURSOR_WIDTH - CURSOR_X_OFFSET);
    }

    /**
     * 鼠标点击：获得焦点，定位光标（交互网格左下角为原点）
     * */
    @Override
    public boolean click(GridPoint2 interactPos, int button) {
        if (!isEnabled() || !isVisible()) return false;

        //让ui屏幕设置这个组件是焦点
        getScreen().setFocusComponent(this);

        this.cursorBlinkTimer = 0;
        this.cursorVisible = true;
        this.maxLengthWarningTimer = 0f;
        this.resetBackspaceRepeat();

        Vector2 mouseUIPosition = Util.getMouseUIPosition();
        float relativeX = mouseUIPosition.x - getAbsX();
        setCursorFromRelativeX(relativeX);

        this.selectionStart = -1; // 点击清除选中

        return false;
    }

    /**
     * 根据相对于组件左边界的距离设置光标索引
     * @param relativeX 距离组件左边缘的距离（0 ~ width）
     */
    private void setCursorFromRelativeX (float relativeX) {
        //绘制的文字可能已经向左滚动，点击坐标要加上偏移才能对应到文本中的实际位置
        float clickX = relativeX - this.paddingLeft + this.horizontalScrollOffset;
        if (clickX <= 0) {
            this.cursorIndex = 0;
            return;
        }

        final int length = this.textStringBuilder.length();
        try (TextUtil.FontScope font = TextUtil.useFont(this.getFontHolder(), this.renderSize)) {
            //字符之间的组合可能会导致宽度计算有差异，这个算法才是对的，非必要勿动
            float prevPrefixWidth = 0f;
            for (int i = 0; i < length; i++) {
                String prefix = this.textStringBuilder.substring(0, i + 1);
                float prefixWidth = font.measureColored(prefix);
                float charWidth = prefixWidth - prevPrefixWidth;
                if (prevPrefixWidth + (charWidth / 2f) >= clickX) {
                    this.cursorIndex = i;
                    return;
                }
                prevPrefixWidth = prefixWidth;
            }
            this.cursorIndex = length;
        }
    }

    /**
     * 输入字符（最终提交）—— 完美支持中文、英文等
     */
    @Override
    public boolean keyTyped(char character) {
        if (!isFocused() || !isEnabled()) return false;
        //控制字符由 keyDown 处理
        if (character == '\b' || character == '\t' || character == '\n' ||
            character == '\r' || character == 127) return false;

        if (this.textStringBuilder.length() >= this.maxLength) {
            //每次试图超出最大字符数时，光标都会变红一小段时间作为提醒
            this.maxLengthWarningTimer = MAX_LENGTH_WARNING_DURATION;
            this.cursorBlinkTimer = 0f;
            this.cursorVisible = true;
            return false;
        }

        //若存在选中，先删除选中文本
        if (this.selectionStart != -1 &&    this.selectionStart != this.cursorIndex) {
            deleteSelection();
        }

        this.textStringBuilder.insert(this.cursorIndex, character);
        this.cursorIndex++;
        this.selectionStart = -1;
        this.maxLengthWarningTimer = 0f;
        return false;
    }

    /**
     * 按键处理（方向键、退格、删除、Home/End、回车、ESC）
     * */
    @Override
    public boolean keyDown(int keycode) {
        if (!isFocused() || !isEnabled()) return false;

        switch (keycode) {
            case Input.Keys.BACKSPACE:
                //操作系统的键盘重复同样会触发keyDown，这里只处理首次按下，其余交给update
                if (!this.backspaceHeld && this.deleteBackward()) {
                    this.backspaceHeld = true;
                    this.backspaceRepeating = false;
                    this.backspaceRepeatTimer = 0f;
                    this.backspaceRepeatInterval = BACKSPACE_INITIAL_REPEAT_INTERVAL;
                    this.maxLengthWarningTimer = 0f;
                }
                break;
            case Input.Keys.FORWARD_DEL:
                if (selectionStart != -1 && selectionStart != cursorIndex) {
                    deleteSelection();
                    this.maxLengthWarningTimer = 0f;
                } else if (cursorIndex < textStringBuilder.length()) {
                    textStringBuilder.deleteCharAt(cursorIndex);
                    this.maxLengthWarningTimer = 0f;
                }
                break;
            case Input.Keys.LEFT:
                if (cursorIndex > 0) {
                    selectionStart = -1; // 移动时清除选中（若需扩展选中，可添加Shift判定）
                    cursorIndex--;
                }
                break;
            case Input.Keys.RIGHT:
                if (cursorIndex < textStringBuilder.length()) {
                    selectionStart = -1;
                    cursorIndex++;
                }
                break;
            case Input.Keys.HOME:
                cursorIndex = 0;
                selectionStart = -1;
                break;
            case Input.Keys.END:
                cursorIndex = textStringBuilder.length();
                selectionStart = -1;
                break;

            case Input.Keys.ENTER:
            case Input.Keys.ESCAPE:
                //失焦
                getScreen().setFocusComponent(null);
                break;

            default:
                return false;
        }
        return true;
    }

    /**
     * 松开退格键时结束加速删除，之后的新一次按下会重新从初始节奏开始。
     */
    @Override
    public boolean keyUp (int keycode) {
        if (keycode == Input.Keys.BACKSPACE) {
            this.resetBackspaceRepeat();
            return true;
        }
        return false;
    }

    /**
     * 删除当前选中的文本，并将光标置于原选中起始位置
     * */
    private void deleteSelection () {
        int start = Math.min(selectionStart, cursorIndex);
        int end   = Math.max(selectionStart, cursorIndex);
        textStringBuilder.delete(start, end);
        cursorIndex = start;
        selectionStart = -1;
    }

    /**
     * 获取指定索引前的文本宽度（用于光标定位）
     * */
    private float getTextWidthBeforeIndex (int index, TextUtil.FontScope font) {
        if (index <= 0) return 0f;

        String before = textStringBuilder.substring(0, index);
        return font.measureColored(before);
    }

    /**
     * 获取BitmapFont
     * */
    public BitmapFont getFont () {
        return this.getFontHolder().getFont();
    }

    /**
     * 获取文本
     * */
    public String getText () {
        return this.textStringBuilder.toString();
    }

    /** 获取光标在文本中的下标，取值从0到文本长度。 */
    public int getCursorIndex () {
        return this.cursorIndex;
    }

    /** 将光标移动到指定文本下标，越界时夹到有效范围内，并取消选区。 */
    public void setCursorIndex (int index) {
        this.cursorIndex = Math.max(0, Math.min(index, this.textStringBuilder.length()));
        this.selectionStart = -1;
        this.resetBackspaceRepeat();
        this.maxLengthWarningTimer = 0f;
        this.cursorVisible = true;
        this.cursorBlinkTimer = 0f;
    }

    public UITextField setText (String newText) {
        this.textStringBuilder.setLength(0);
        this.textStringBuilder.append(newText);
        this.cursorIndex = textStringBuilder.length();
        this.selectionStart = -1;
        this.horizontalScrollOffset = 0f;
        this.maxLengthWarningTimer = 0f;
        this.resetBackspaceRepeat();
        return this;
    }

    public StringBuilder getTextStringBuilder () {
        return this.textStringBuilder;
    }

    public UITextField setTextStringBuilder (StringBuilder newStringBuilder) {
        this.textStringBuilder = newStringBuilder;
        this.horizontalScrollOffset = 0f;
        this.maxLengthWarningTimer = 0f;
        this.resetBackspaceRepeat();
        return this;
    }

    public UITextField setMaxLength(int maxLength) {
        this.maxLength = maxLength;
        return this;
    }

    /** 提示文字持有 Text，绘制时才解析当前语言。输入框中的用户内容仍为 String。 */
    public UITextField setTipText (Text tipText) {
        this.tipText = tipText == null ? Text.literal("") : tipText;
        return this;
    }

    /** 直接给定字符串时作为字面提示，不查语言包。 */
    public UITextField setTipText (String tipText) {
        return this.setTipText(Text.literal(tipText));
    }

    // 样式设置方法（链式调用）
    public UITextField setPadding (float left, float right) {
        this.paddingLeft = left;
        this.paddingRight = right;
        return this;
    }

    public UITextField setTextColor (Color color) {
        this.textColor = color;
        return this;
    }

    public Color getTextColor () {
        return this.textColor;
    }

    public Text getTipText () {
        return this.tipText;
    }

    public Color getTipTextColor () {
        return this.tipTextColor;
    }

    public UITextField setTipTextColor (Color tipTextColor) {
        this.tipTextColor = tipTextColor;
        return this;
    }

    public int getMaxLength () {
        return this.maxLength;
    }

    public FontHolder getFontHolder () {
        return this.fontHolder;
    }

    public UITextField setFontHolder (FontHolder fontHolder) {
        this.fontHolder = fontHolder;
        return this;
    }

    public float getRenderSize () {
        return this.renderSize;
    }

    public UITextField setRenderSize (float renderSize) {
        if (!Float.isFinite(renderSize) || renderSize <= 0f) {
            throw new IllegalArgumentException("renderSize must be finite and positive");
        }
        this.renderSize = renderSize;
        return this;
    }

    public NinePatch getBackgroundPatch () {
        return this.backgroundPatch;
    }

    public UITextField setBackgroundPatch (NinePatch backgroundPatch) {
        this.backgroundPatch = backgroundPatch;
        return this;
    }

    public NinePatch getCursorPatch () {
        return this.cursorPatch;
    }

    public UITextField setCursorPatch (NinePatch cursorPatch) {
        this.cursorPatch = cursorPatch;
        return this;
    }
}
