package ttk.muxiuesd.command;

import java.util.List;
import java.util.regex.Pattern;

/** 命令参数及带上下文的参数转换；转换失败抛出可直接展示给玩家的异常。 */
public class CommandArguments {
    private static final Pattern INTEGER_PATTERN = Pattern.compile("[+-]?\\d+");
    private static final Pattern DECIMAL_PATTERN = Pattern.compile(
        "[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");

    private final List<String> arguments;

    public CommandArguments (List<String> arguments) {
        this.arguments = List.copyOf(arguments);
    }

    public int size () {
        return this.arguments.size();
    }

    public boolean isEmpty () {
        return this.arguments.isEmpty();
    }

    public String get (int index) {
        return this.arguments.get(index);
    }

    public List<String> asList () {
        return this.arguments;
    }

    /** 校验参数个数在闭区间内，错误信息说明最少或最多允许的个数。 */
    public void requireCount (int min, int max) {
        if (this.size() < min) {
            throw new CommandArgumentException("参数不足：至少需要 " + min + " 个参数");
        }
        if (this.size() > max) {
            throw new CommandArgumentException("参数过多：最多允许 " + max + " 个参数");
        }
    }

    public float requireCoordinate (int index) {
        String raw = this.get(index);
        if (!DECIMAL_PATTERN.matcher(raw).matches()) {
            throw new CommandArgumentException("坐标不是有效的十进制数：" + raw);
        }
        double parsed;
        try {
            parsed = Double.parseDouble(raw);
        } catch (NumberFormatException exception) {
            throw new CommandArgumentException("坐标不是有效的十进制数：" + raw);
        }
        if (!Double.isFinite(parsed)) {
            throw new CommandArgumentException("坐标超出范围：" + raw);
        }
        float coordinate = (float) parsed;
        if (!Float.isFinite(coordinate)) {
            throw new CommandArgumentException("坐标超出范围：" + raw);
        }
        return coordinate == 0f ? 0f : coordinate;
    }

    public int requirePositiveInt (int index, int max) {
        String raw = this.get(index);
        if (!INTEGER_PATTERN.matcher(raw).matches()) {
            throw new CommandArgumentException("数量必须是整数：" + raw);
        }
        int value;
        try {
            value = Integer.parseInt(raw);
        } catch (NumberFormatException exception) {
            throw new CommandArgumentException("数量超出范围：1~" + max + "（输入：" + raw + "）");
        }
        if (value <= 0) {
            throw new CommandArgumentException("数量必须是正整数：" + raw);
        }
        if (value > max) {
            throw new CommandArgumentException("数量不能超过 " + max + "：" + raw);
        }
        return value;
    }
}
