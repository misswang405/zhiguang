package com.tongji.agent.service;

import com.tongji.agent.exception.AgentException;
import java.util.Locale;
import java.util.regex.Pattern;

/** 协议要求十进制正整数 ID 和标准 UUID v4。统一大小写后再用于数据库和内存任务键。 */
public final class AgentIds {
    private static final Pattern REQUEST = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);

    private AgentIds() {}

    public static long id(String raw) {
        if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) throw AgentException.invalid();
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw AgentException.invalid();
        }
    }

    public static String request(String raw) {
        if (raw == null || !REQUEST.matcher(raw).matches()) throw AgentException.invalid();
        return raw.toLowerCase(Locale.ROOT);
    }

    public static String question(String raw) {
        if (raw == null) throw AgentException.invalid();
        // 单次线性扫描首尾空白，避免对长空白串使用带回溯的正则。与前端 trim 一样接受全角空格。
        int start = 0;
        int end = raw.length();
        while (start < end && blank(raw.charAt(start))) start++;
        while (end > start && blank(raw.charAt(end - 1))) end--;
        String text = raw.substring(start, end);
        if (text.isEmpty() || text.codePointCount(0, text.length()) > 4000) throw AgentException.invalid();
        return text;
    }

    private static boolean blank(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value) || value == '\uFEFF';
    }
}
