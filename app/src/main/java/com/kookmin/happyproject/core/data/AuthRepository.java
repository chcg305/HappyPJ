package com.kookmin.happyproject.core.data;

import com.kookmin.happyproject.core.model.User;

/**
 * 가입과 로그인.  담당 : 몸통(공통) — 이 파일은 고치지 않는다.
 *
 * 화면 : LoginActivity
 */
public interface AuthRepository {

    /** 가입. 이미 있는 이메일이면 -1 */
    long signUp(String name, String email, String password);

    /** 로그인. 맞지 않으면 -1 */
    long login(String email, String password);

    /** 로그인한 사람. 없으면 null */
    User currentUser();
}
