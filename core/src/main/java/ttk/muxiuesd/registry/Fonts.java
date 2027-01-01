package ttk.muxiuesd.registry;

import game.muxiuesd.bedrockcore.font.FontHolder;
import game.muxiuesd.bedrockcore.font.FontManager;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.id.Identifier;

/**
 * 字体注册
 * */
public class Fonts {
    /** UI 字体的栅格大小；实际显示大小由使用处的 renderSize 指定。 */
    public static final int MC_RASTER_SIZE = 16;
    /** UI 常用的实际显示大小（像素），不是栅格大小。 */
    public static final float MC_RENDER_SIZE = 8f;

    public static void init() {}

    public static FontHolder MC = register("mc_font", MC_RASTER_SIZE);

    public static FontHolder register (String name, int rasterSize) {
        return FontManager.registerFont(Identifier.of(Fight.ID(name)),
            UnifiedFileUtil.internalFile(Fight.FontPath(name)), rasterSize);
    }
}
