package com.tiaoxiu.v4.common;

import java.util.Set;
import java.util.regex.Pattern;

/** 极简富文本白名单过滤：只保留排版标签与安全属性，阻断 script/on* /javascript:。 */
public final class HtmlSanitizer {
    private HtmlSanitizer() {}

    /** 还原数字实体与常见命名实体（只处理安全相关字符，避免破坏正常文本）。 */
    private static String decodeEntities(String s) {
        if (s.indexOf('&') < 0) return s;
        String out = s;
        for (int pass = 0; pass < 2; pass++) {
            java.util.regex.Matcher m = ENTITY.matcher(out);
            StringBuffer sb = new StringBuffer();
            boolean changed = false;
            while (m.find()) {
                try {
                    int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                    if (cp <= 0 || cp > 0x10FFFF) { m.appendReplacement(sb, "&#" + m.group(2) + ";"); continue; }
                    m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(new String(Character.toChars(cp))));
                    changed = true;
                } catch (Exception e) {
                    m.appendReplacement(sb, "&#" + m.group(2) + ";");
                }
            }
            m.appendTail(sb);
            out = sb.toString()
                    .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'");
            if (!changed && pass == 1) break;
        }
        return out;
    }

    private static final Set<String> TAGS = Set.of(
            "p", "br", "b", "strong", "i", "em", "u", "s", "span", "div",
            "ul", "ol", "li", "h1", "h2", "h3", "h4", "blockquote", "pre", "code",
            "table", "thead", "tbody", "tr", "th", "td", "img", "a", "hr", "font");

    private static final Pattern SCRIPT = Pattern.compile("(?is)<\\s*(script|style|iframe|object|embed)[^>]*>.*?<\\s*/\\s*\\1\\s*>");
    private static final Pattern EVENT = Pattern.compile("(?i)\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern JS_URL = Pattern.compile("(?i)java\\s*script\\s*:");
    private static final Pattern DANGER_URL = Pattern.compile("(?i)(vbscript\\s*:|data\\s*:\\s*text/html)");
    private static final Pattern BAD_TAG = Pattern.compile("(?i)<\\s*/?\\s*([a-z0-9]+)([^>]*)>");
    private static final Pattern ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]+);");

    public static String clean(String html) {
        if (html == null) return "";
        // 先还原实体，避免 &#106;avascript: / java&#10;script: 绕过正则
        String s = decodeEntities(html);
        s = s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "");   // 去掉不可见控制字符
        s = SCRIPT.matcher(s).replaceAll("");
        s = EVENT.matcher(s).replaceAll("");
        s = JS_URL.matcher(s).replaceAll("");
        s = DANGER_URL.matcher(s).replaceAll("");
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
