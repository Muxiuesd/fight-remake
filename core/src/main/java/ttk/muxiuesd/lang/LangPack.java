package ttk.muxiuesd.lang;

import com.badlogic.gdx.files.FileHandle;
import game.muxiuesd.bedrockcore.util.FileUtil;
import game.muxiuesd.bedrockcore.util.Log;
import game.muxiuesd.bedrockcore.data.JsonDataReader;
import ttk.muxiuesd.id.Identifier;

import java.util.HashMap;

/**
 * 语言包：持有一种语言的类
 * */
public class LangPack {
    private final Identifier identifier; //语言id
    private final String name; //语言的名字

    private final HashMap<String, String> texts;    //文本映射


    public LangPack (Identifier identifier, String name) {
        this.identifier = identifier;
        this.name = name;
        this.texts = new HashMap<>();
    }

    /**
     * 加载文本翻译
     * */
    public void loadTexts (FileHandle fileHandle) {
        if (!fileHandle.exists()) return;

        JsonDataReader jsonDataReader = new JsonDataReader(FileUtil.readText(fileHandle));
        jsonDataReader.getParse().forEach(textValue -> {
            String key = textValue.name();
            this.setText(key, jsonDataReader.readString(key));
        });

        Log.print(this.getClass().getName(), "语言：" + this.getName() + " 的文本配置文件加载完毕！");
    }

    /**
     * 获取文本
     * */
    public String getText (String textKey) {
        //如果获取不到翻译，就返回键作为文本
        String text = this.getTextsMap().get(textKey);
        return text == null ? textKey : text;
    }

    /**
     * 查找当前语言包里的原文。缺失与刻意配置的空字符串会被区分开。
     * @return 命中的文本（可能为空字符串），缺失时为 null
     */
    public String findText (String textKey) {
        return this.getTextsMap().get(textKey);
    }

    /**
     * 设置文本
     * */
    public void setText (String textKey, String text) {
        this.getTextsMap().put(textKey, text);
    }

    /**
     * 获取文本映射
     * */
    public HashMap<String, String> getTextsMap () {
        return this.texts;
    }

    public String getId () {
        return this.identifier.getID();
    }

    public Identifier getIdentifier () {
        return this.identifier;
    }

    public String getName () {
        return this.name;
    }
}
