package com.kookmin.happyproject.data;

/** 가입과 비밀번호 변경만 강화한다. 기존 계정의 로그인 비밀번호에는 적용하지 않는다. */
public final class AccountPolicy {
    private AccountPolicy() {}

    public static boolean validNewPassword(String password) {
        if (password == null || password.length() < 8) return false;
        boolean letter = false, number = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            letter |= c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
            number |= c >= '0' && c <= '9';
        }
        return letter && number;
    }
}
