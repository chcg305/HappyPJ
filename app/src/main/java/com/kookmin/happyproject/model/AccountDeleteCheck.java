package com.kookmin.happyproject.model;

import java.util.ArrayList;
import java.util.List;

/** 탈퇴 확인에서 보여 줄 이름. 팀을 지울 권한은 실행할 때 서버에서 다시 확인한다. */
public class AccountDeleteCheck {
    public final List<String> transferProjectNames = new ArrayList<>();
    public final List<String> soloProjectNames = new ArrayList<>();
}
