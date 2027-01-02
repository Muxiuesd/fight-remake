package ttk.muxiuesd.lang;

import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.id.Identifier;
import ttk.muxiuesd.registrant.Registries;

/**
 * 游戏的语言国际化系统
 * */
public class FI18N {
    public static void init () {
        Log.print(FI18N.class.getName(), "加载游戏语言配置文件……");
    }

    public static final LangPack ZH_CN = register("zh_cn", "中文");
    public static final LangPack EN_US = register("en_us", "English");


    public static LangPack register (String namespace, String name) {
        //根据namespace加载语言文件
        return register(Identifier.of(Fight.ID(namespace)), name, Fight.LangPath(namespace));
    }

    /**
     * 注册一种语言包
     * */
    public static LangPack register (Identifier identifier, String name, String langFilePath) {
        LangPack langPack = new LangPack(identifier, name);
        langPack.loadTexts(UnifiedFileUtil.internalFile(langFilePath));
        return Registries.LANG_HOLDER.register(langPack.getIdentifier(), langPack);
    }

    private static LangPack curLang;
    private static int languageVersion;

    /**
     * 当前游戏的语言配置
     * */
    public static LangPack curLang () {
        if (curLang == null) {
            curLang = ZH_CN;
        }
        return curLang;
    }

    /**
     * 切换当前语言。文本持有者不会缓存翻译结果，因此切换后下一次解析与绘制会使用新语言；
     * {@link #getLanguageVersion()} 为需要语言失效判断的显示缓存提供单调递增的版本号。
     */
    public static void setCurLang (LangPack langPack) {
        if (langPack == null) {
            throw new IllegalArgumentException("langPack must not be null");
        }
        if (curLang == langPack) return;
        curLang = langPack;
        languageVersion++;
    }

    /** 每次切换语言时递增。 */
    public static int getLanguageVersion () {
        return languageVersion;
    }
}
