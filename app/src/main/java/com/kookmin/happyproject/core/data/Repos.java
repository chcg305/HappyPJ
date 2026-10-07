package com.kookmin.happyproject.core.data;

import android.content.Context;

import com.kookmin.happyproject.core.data.fake.FakeDocRepository;
import com.kookmin.happyproject.core.data.fake.FakeHomeRepository;
import com.kookmin.happyproject.core.data.fake.FakeNewsRepository;
import com.kookmin.happyproject.core.data.fake.FakeRoleRepository;
import com.kookmin.happyproject.core.data.fake.FakeScheduleRepository;
import com.kookmin.happyproject.core.data.local.AuthLocalRepository;
import com.kookmin.happyproject.core.data.local.TeamLocalRepository;

/**
 * 화면이 쓸 저장소를 한곳에서 내준다.
 *
 * ────────────────────────────────────────────────
 *  자기 모듈을 다 만들면, 아래에서 자기 줄 하나만 바꾼다.
 *
 *    before : return new FakeHomeRepository();
 *    after  : return new HomeLocalRepository(c);
 *
 *  줄 하나만 건드리므로 다섯 명이 같이 고쳐도 충돌이 거의 없다.
 *  화면은 이 클래스만 보고, SQL 은 모른다.
 * ────────────────────────────────────────────────
 */
public final class Repos {

    private Repos() {}

    // 몸통(공통) — 이미 실제 구현이다
    public static AuthRepository auth(Context c) { return new AuthLocalRepository(c); }
    public static TeamRepository team(Context c) { return new TeamLocalRepository(c); }

    // 홈 담당자
    public static HomeRepository home(Context c) { return new FakeHomeRepository(); }

    // 일정 담당자
    public static ScheduleRepository schedule(Context c) { return new FakeScheduleRepository(); }

    // 역할 담당자
    public static RoleRepository role(Context c) { return new FakeRoleRepository(); }

    // 문서 담당자
    public static DocRepository doc(Context c) { return new FakeDocRepository(); }

    // 소식 담당자
    public static NewsRepository news(Context c) { return new FakeNewsRepository(); }
}
