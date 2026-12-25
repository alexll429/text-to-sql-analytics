package com.xule.text2sql.guard;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts a single candidate SQL string from raw model output.
 * It only removes a Markdown code fence; it does not decide whether the SQL
 * is safe. That is SqlGuard's job.
 */
public final class SqlExtractor {

    private static final Pattern FENCE = Pattern.compile("(?is)```(?:sql|mysql)?\\s*(.*?)```");

    private SqlExtractor() {
    }

    public static String extract(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        Matcher matcher = FENCE.matcher(text);
        if (matcher.find()) {
            text = matcher.group(1).trim();
        }
        return text;
    }
}
