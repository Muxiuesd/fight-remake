package ttk.muxiuesd.ui.text;

import com.badlogic.gdx.graphics.Color;
import ttk.muxiuesd.Fight;
import ttk.muxiuesd.lang.FI18N;
import ttk.muxiuesd.lang.LangPack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Supplier;

/**
 * 游戏的文本类。
 * <p>文本默认是语言键，在每次 {@link #getString()} 时按当前语言解析；{@link #literal(String)}
 * 创建的文本不查语言包。模板中的 {@code {索引}} 参数支持任意数量，可以保存标量、嵌套
 * {@link Text} 或 {@link Supplier}。每轮解析会先对每个参数求值一次，再单次扫描模板替换占位符：
 * 参数值里的花括号不会被再次替换，没有赋值的参数会原样保留占位符。</p>
 * <p>Text 负责选择文案与组装数据；解析结果仍可包含 {@code &&x} 颜色标记，交给渲染层处理。</p>
 */
public class Text {
    public static final Text NULL_TEXT = Text.ofText(Fight.ID("null_text"));
    public static final String COLOR_MARK = "&&";   //颜色标记
    public static HashMap<Character, Color> COLOR_MAP = new HashMap<>();
    /** 旧版固定数组的容量；保留这个常量仅为兼容旧调用，参数数量现在不受限制。 */
    public static final int DEFAULT_ARGS = 10;
    private static final Object UNSET = new Object();
    static {
        COLOR_MAP.put('r', Color.RED);
        COLOR_MAP.put('g', Color.GREEN);
        COLOR_MAP.put('b', Color.BLUE);
        COLOR_MAP.put('y', Color.YELLOW);
        COLOR_MAP.put('c', Color.CYAN);
        COLOR_MAP.put('m', Color.MAGENTA);
        COLOR_MAP.put('o', Color.ORANGE);
        COLOR_MAP.put('p', Color.PINK);
        COLOR_MAP.put('w', Color.WHITE);
        COLOR_MAP.put('k', Color.BLACK);
        COLOR_MAP.put('l', Color.LIGHT_GRAY);
        COLOR_MAP.put('d', Color.DARK_GRAY);
        COLOR_MAP.put('a', Color.GRAY);
    }

    /** 物品相关的文本。 */
    public static Text ofItem (String itemId) {
        return new Text().add("item.").add(itemId).build();
    }

    /** 纯文本。 */
    public static Text ofText (String textId) {
        return new Text().add("text.").add(textId).build();
    }

    /** 状态效果的文本。 */
    public static Text ofEffect (String effectId) {
        return new Text().add("effect.").add(effectId).build();
    }

    /** 最基础的文本，键由调用方完整给出。 */
    public static Text of (String textKey) {
        return new Text().setKey(textKey);
    }

    /** 字面文本：不查语言包，但仍参与参数替换与颜色标记解析。 */
    public static Text literal (String value) {
        Text text = new Text();
        text.literal = true;
        text.textKey = value == null ? "" : value;
        text.args.clear();
        return text;
    }

    private String textKey = "text.null_text";
    private final StringBuilder stringBuilder = new StringBuilder();
    private final List<Object> args = new ArrayList<>();   //文本的格式化参数
    private boolean literal;

    public Text () {
    }

    /** 获取文本长度，返回文本参数格式化后的字符总数。 */
    public int getLength() {
        return this.getString().length();
    }

    /** 使用临时参数数组和当前语言解析。数组中的 null 作为显式参数值显示为 NULL；越界未提供的参数保留占位符。
     * 常规参数应通过 {@link #set(int, Object)} 保存。 */
    public String getString (Object[] args) {
        return this.getString(FI18N.curLang(), args);
    }

    /** 使用当前游戏的语言包解析文本。 */
    public String getString () {
        return this.getString(FI18N.curLang());
    }

    /** 指定语言包解析文本（不改变当前语言）。 */
    public String getString (LangPack langPack) {
        return this.format(langPack, this.args);
    }

    /** 使用指定语言包和临时参数数组解析文本。 */
    public String getString (LangPack langPack, Object[] args) {
        List<Object> values = new ArrayList<>();
        if (args != null) {
            for (Object arg : args) values.add(arg);
        }
        return this.format(langPack, values);
    }

    private String format (LangPack langPack, List<Object> rawArgs) {
        LangPack language = langPack == null ? FI18N.curLang() : langPack;
        String template;
        if (this.literal) {
            template = this.textKey == null ? "" : this.textKey;
        } else {
            template = language.findText(this.textKey);
            if (template == null) template = FI18N.ZH_CN.findText(this.textKey);
            if (template == null) template = this.textKey == null ? "" : this.textKey;
        }

        //参数先求值且只求值一次；占位符替换随后单次扫描原始模板，不重新扫描已插入的值。
        String[] evaluated = new String[rawArgs.size()];
        for (int i = 0; i < rawArgs.size(); i++) {
            Object arg = rawArgs.get(i);
            if (arg != UNSET) evaluated[i] = evaluateArgument(arg, language);
        }

        StringBuilder result = new StringBuilder(template.length() + 16);
        int i = 0;
        while (i < template.length()) {
            if (template.charAt(i) == '{') {
                int digitEnd = i + 1;
                while (digitEnd < template.length() && Character.isDigit(template.charAt(digitEnd))) digitEnd++;
                if (digitEnd > i + 1 && digitEnd < template.length() && template.charAt(digitEnd) == '}') {
                    int index = parseIndex(template, i + 1, digitEnd);
                    if (index >= 0 && index < rawArgs.size() && rawArgs.get(index) != UNSET) {
                        result.append(evaluated[index]);
                        i = digitEnd + 1;
                        continue;
                    }
                    //没有赋值的参数：原样保留占位符。
                    result.append(template, i, digitEnd + 1);
                    i = digitEnd + 1;
                    continue;
                }
            }
            result.append(template.charAt(i));
            i++;
        }
        return result.toString();
    }

    private static String evaluateArgument (Object arg, LangPack langPack) {
        if (arg == null) return "NULL";
        if (arg instanceof Text text) return text.getString(langPack);
        if (arg instanceof Supplier<?> supplier) return evaluateArgument(supplier.get(), langPack);
        return arg.toString();
    }

    private static int parseIndex (String template, int start, int end) {
        if (end - start > 9) return -1;
        long value = 0;
        for (int i = start; i < end; i++) {
            char c = template.charAt(i);
            if (c < '0' || c > '9') return -1;
            value = value * 10 + (c - '0');
        }
        return value > Integer.MAX_VALUE ? -1 : (int) value;
    }

    /** 添加键值（旧版拼接构造方式）。 */
    public Text add (String str) {
        this.stringBuilder.append(str);
        return this;
    }

    /** 构建旧版拼接出来的键。 */
    public Text build () {
        this.setKey(this.stringBuilder.toString());
        this.clear();
        return this;
    }

    public Text clear () {
        this.stringBuilder.setLength(0);
        return this;
    }

    /** 设置要格式化的位置的值。索引可以从 0 开始任意增大，不必预留容量。 */
    public Text set (int index, Object object) {
        if (index < 0) throw new IllegalArgumentException("index must not be negative");
        while (this.args.size() <= index) this.args.add(UNSET);
        this.args.set(index, object);
        return this;
    }

    /** 将文本设为语言键并退出字面文本模式。 */
    public Text setKey (String textKey) {
        this.literal = false;
        this.textKey = textKey;
        return this;
    }

    public String getKey () {
        return this.textKey;
    }

    /** 参数快照；未赋值的槽位为 null。正常解析不会把空槽位当作显式 NULL。 */
    public Object[] getArgs () {
        Object[] snapshot = new Object[this.args.size()];
        for (int i = 0; i < snapshot.length; i++) {
            Object arg = this.args.get(i);
            snapshot[i] = arg == UNSET ? null : arg;
        }
        return snapshot;
    }

    public boolean isLiteral () {
        return this.literal;
    }
}
