package ttk.muxiuesd.config;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import game.muxiuesd.bedrockcore.data.JsonDataWriter;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.util.UnifiedFileUtil;
import ttk.muxiuesd.lang.FI18N;
import ttk.muxiuesd.lang.LangPack;

/**
 * 全局游戏设置：与存档无关，独立保存在 config/settings.json。
 * <p>
 * 配置中只保存语言包的稳定标识，不保存展示给玩家的语言名称。
 */
public final class GameSettings {
    public static final String DIRECTORY = "config/";
    public static final String FILE_NAME = "settings.json";

    private static final String TAG = GameSettings.class.getName();
    private static final String LANGUAGE_KEY = "language";
    private static final GameSettings INSTANCE = new GameSettings();

    private GameSettings () {
    }

    public static GameSettings getInstance () {
        return INSTANCE;
    }

    /**
     * 读取设置并应用语言；缺失、损坏或不支持的语言都回退到默认中文。
     */
    public void load () {
        //设置文件缺失或不合法时也确保回到明确的中文默认值
        FI18N.setCurLang(FI18N.ZH_CN);
        FileHandle settingsFile = null;
        try {
            settingsFile = UnifiedFileUtil.getFile(DIRECTORY, FILE_NAME);
            if (!settingsFile.exists() || settingsFile.isDirectory()) return;

            JsonValue root = new JsonReader().parse(settingsFile.readString("UTF-8"));
            if (root == null || !root.isObject()) {
                Log.error(TAG, "设置文件不是有效的 JSON 对象，使用默认语言：" + settingsFile.path());
                return;
            }

            JsonValue languageValue = root.get(LANGUAGE_KEY);
            if (languageValue == null || !languageValue.isString()) {
                Log.error(TAG, "设置文件缺少语言标识，使用默认语言：" + settingsFile.path());
                return;
            }

            LangPack language = findSupportedLanguage(languageValue.asString());
            if (language == null) {
                Log.error(TAG, "设置文件中的语言不受支持，使用默认语言：" + languageValue.asString());
                return;
            }
            FI18N.setCurLang(language);
        } catch (RuntimeException e) {
            String path = settingsFile != null ? settingsFile.path() : DIRECTORY + FILE_NAME;
            Log.error(TAG, "读取设置失败，使用默认语言：" + path, e);
        }
    }

    /**
     * 在中文与英文之间切换语言并立即保存。写入失败不会撤销本次进程内切换。
     */
    public void toggleLanguage () {
        FI18N.setCurLang(FI18N.curLang() == FI18N.ZH_CN ? FI18N.EN_US : FI18N.ZH_CN);
        saveLanguage();
    }

    /**
     * 保存当前语言。写文件失败只记录错误，不影响本进程已经生效的语言。
     */
    public void saveLanguage () {
        try {
            String content = new JsonDataWriter()
                .objStart()
                    .writeString(LANGUAGE_KEY, FI18N.curLang().getId())
                .objEnd()
                .getResult();
            if (!UnifiedFileUtil.dirExists(DIRECTORY)) {
                UnifiedFileUtil.createDir(DIRECTORY);
            }
            UnifiedFileUtil.writeFileAtomic(DIRECTORY, FILE_NAME, content);
        } catch (RuntimeException e) {
            Log.error(TAG, "保存语言设置失败，本次切换仍然有效：" + DIRECTORY + FILE_NAME, e);
        }
    }

    private static LangPack findSupportedLanguage (String identifier) {
        if (FI18N.ZH_CN.getId().equals(identifier)) return FI18N.ZH_CN;
        if (FI18N.EN_US.getId().equals(identifier)) return FI18N.EN_US;
        return null;
    }
}
