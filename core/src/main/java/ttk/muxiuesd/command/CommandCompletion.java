package ttk.muxiuesd.command;

import java.util.List;

/**
 * 一次补全计算的不可变结果。
 *
 * @param start      需要被候选替换的文本起点（包含）
 * @param end        需要被候选替换的文本终点（不包含）
 * @param candidates 按顺序排列的候选，可能为空
 */
public record CommandCompletion (int start, int end, List<String> candidates) {
    public CommandCompletion {
        candidates = List.copyOf(candidates);
    }

    public static final CommandCompletion EMPTY = new CommandCompletion(0, 0, List.of());

    public boolean isEmpty () {
        return this.candidates.isEmpty();
    }
}
