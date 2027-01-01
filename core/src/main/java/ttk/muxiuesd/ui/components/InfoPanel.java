package ttk.muxiuesd.ui.components;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.GridPoint2;
import game.muxiuesd.bedrockcore.app.ui.components.UIPanel;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.key.KeyBindings;
import ttk.muxiuesd.registry.Fonts;
import ttk.muxiuesd.ui.components.infoentries.InfoEntryBiome;
import ttk.muxiuesd.ui.components.infoentries.InfoEntryFPS;
import ttk.muxiuesd.ui.components.infoentries.InfoEntryMemory;
import ttk.muxiuesd.ui.components.infoentries.InfoEntryPosition;
import ttk.muxiuesd.ui.text.Text;
import ttk.muxiuesd.util.TextUtil;
import ttk.muxiuesd.util.Util;

import java.util.ArrayList;
import java.util.List;

/**
 * 信息面板（仿 Minecraft F3 调试信息面板）
 * <p>
 * 显示若干条信息条目，至上而下排列。每一条目占一行，行背景为半透明黑色框，文字用游戏字体渲染。
 * 按 I 键开关本面板。
 */
public class InfoPanel extends UIPanel {
    /// 行相关尺寸
    public static final float ROW_SPACING = 1f;          //行与行之间的间距
    public static final float BOX_PADDING_X = 4f;        //半透明黑框的左右内边距
    public static final float BOX_PADDING_Y = 1f;        //半透明黑框的上下内边距
    public static final float FONT_RENDER_SIZE = Fonts.MC_RENDER_SIZE; //信息字体实际显示大小
    public static final float BOX_ALPHA = 0.3f;   //半透明黑框的不透明度

    /// 单例模式
    private static InfoPanel INSTANCE;

    public static InfoPanel getInstance () {
        if (INSTANCE == null) {
            INSTANCE = new InfoPanel();
        }
        return INSTANCE;
    }


    private final List<InfoEntry> infoEntries = new ArrayList<>();

    /// 面板锚定（默认停靠屏幕左上角）
    private float marginX = 2f;      //距屏幕左边距
    private float marginY = 4f;      //距屏幕顶边距

    private InfoPanel () {
        super(0, 0, 0, 0, new GridPoint2(1, 1));

        this.addEntry(new InfoEntry(Text.ofText(Fight.ID("info_entry_game_name")))) //游戏名称
            .addEntry(new InfoEntryFPS())       //FPS 信息（每秒刷新，显示上一秒平均帧率）
            .addEntry(new InfoEntryMemory())    //内存使用信息（每秒刷新，显示已使用/分配内存 MB）
            .addEntry(new InfoEntryPosition())  //玩家坐标与高度（实时刷新）
            .addEntry(new InfoEntryBiome());    //玩家当前所在区块的群系（实时刷新）

        //信息面板只展示、不参与交互，禁用交互避免干扰鼠标点击与命中检测
        this.setEnabled(false);
    }

    /**
     * 添加一个信息条目
     */
    public InfoPanel addEntry (InfoEntry entry) {
        this.infoEntries.add(entry);
        return this;
    }

    @Override
    public void update (float delta) {
        //按 I 键开关面板
        if (KeyBindings.InfoPanelToggle.wasJustPressed()) {
            this.setVisible(!this.isVisible());
        }
        if (!this.isVisible()) return;

        this.infoEntries.forEach(entry -> entry.update(delta));

        super.update(delta);
    }

    /**
     * 屏幕视口大小变化时，让面板始终停靠屏幕左上角
     * <p>
     * GUI 坐标系原点在屏幕中心、y 轴向上，因此左上角 = (-width/2 + 边距, height/2 - 边距)
     */
    @Override
    public void resize (float viewportWidth, float viewportHeight) {
        super.resize(viewportWidth, viewportHeight);
        this.setPosition(- viewportWidth / 2f + this.marginX, viewportHeight / 2f - this.marginY);
    }

    @Override
    public void draw (Batch batch, UIPanel parent) {
        if (!this.isVisible()) return;
        if (this.infoEntries.isEmpty()) return;

        try (TextUtil.FontScope font = TextUtil.useFont(Fonts.MC, FONT_RENDER_SIZE)) {
            //作用域中的度量与字形均已按实际显示大小缩放，可直接用于排版。
            float lineHeight = font.getLineHeight();
            //行高 = 字形总高 + 上下内边距，保证黑框能完整包裹字形
            float rowHeight = lineHeight + BOX_PADDING_Y * 2f;

            float x = this.getX();
            float y = this.getY();

            //渲染所有的信息条目
            for (int i = 0; i < this.infoEntries.size(); i++) {
                String text = this.infoEntries.get(i).getTextString();
                //测量文本实际渲染宽度，据此决定黑框宽度
                float textWidth = font.measureColored(text);
                //行的顶部：GUI 坐标系 y 轴向上，面板锚点在顶部，行从上往下排
                float rowTop = y - i * (rowHeight + ROW_SPACING);
                //黑框底部：SpriteBatch.draw 的 y 是矩形的底部，矩形向上延伸 rowHeight，
                //故黑框覆盖 [rowTop-rowHeight, rowTop]，恰好是一行，且首行不超出屏幕顶部
                float boxBottom = rowTop - rowHeight + 1f;
                //文字从行顶边内缩 padding 的顶边换算到字体基线，顶、底都留相同内边距。
                float textBaseline = font.baselineFromTop(rowTop - BOX_PADDING_Y);

                //半透明黑色背景框（方案A：1×1 白像素 + batch.setColor 调整颜色与透明度）
                batch.setColor(0f, 0f, 0f, BOX_ALPHA);
                batch.draw(Util.getWhitePixel(),
                    x, boxBottom,
                    textWidth + BOX_PADDING_X * 2,
                    rowHeight);
                batch.setColor(Color.WHITE);

                //绘制文本（字体绘制参数是基线，字形从基线向上延伸）
                font.drawColored(batch, text, x + BOX_PADDING_X, textBaseline, Color.WHITE);
            }
        }
    }
}
