package com.xule.text2sql.guard;

public record GuardResult(boolean allowed, String sql, String errorCode, String message) {

    public static GuardResult allow(String sql) {
        return new GuardResult(true, sql, null, null);
    }

    public static GuardResult block(String errorCode, String message) {
        return new GuardResult(false, null, errorCode, message);
    }
}
