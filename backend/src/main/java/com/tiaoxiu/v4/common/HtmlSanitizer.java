package com.tiaoxiu.v4.common;

import java.util.Set;
import java.util.regex.Pattern;

/** 极简富文本白名单过滤：只保留排版标签与安全属性，阻断 script/on* /javascript:。 */
public final class HtmlSanitizer {
    private HtmlSanitizer() {}

    private static final Set<String> TAGS = Set.of(
            "p", "br", "b", "strong", "i", "em", "u", "s", "span", "div",
            "ul", "ol", "li", "h1", "h2", "h3", "h4", "blockquote", "pre", "code",
            "table", "thead", "tbody", "tr", "th", "td", "img", "a", "hr", "font");

    private static final Pattern SCRIPT = Pattern.compile("(?is)<\\s*(script|style|iframe|object|embed)[^>]*>.*?<\\s*/\\s*\\1\\s*>");
    private static final Pattern EVENT = Pattern.compile("(?i)\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern JS_URL = Pattern.compile("(?i)javascript\\s*:");
    private static final Pattern BAD_TAG = Pattern.compile("(?i)<\\s*/?\\s*([a-z0-9]+)([^>]*)>");

    public static String clean(String html) {
        if (html == null) return "";
        String s = SCRIPT.matcher(html).replaceAll("");
        s = EVENT.matcher(s).replaceAll("");
        s = JS_URL.matcher(s).replaceAll("");
        // 移除不在白名单里的标签本身，但保留其文本内容
        StringBuilder sb = new StringBuilder();
        var m = BAD_TAG.matcher(s);
        int last = 0;
        while (m.find()) {
            sb.append(s, last, m.start());
            String tag = m.group(1).toLowerCase();
            sb.append(TAGS.contains(tag) ? m.group(0) : "");
            last = m.end();
        }
        sb.append(s.substring(last));
        return sb.toString();
    }
}
