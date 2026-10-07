package com.kookmin.happyproject.core.data.local;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.kookmin.happyproject.core.data.HappyDb;
import com.kookmin.happyproject.core.data.TeamRepository;
import com.kookmin.happyproject.core.data.Templates;
import com.kookmin.happyproject.core.model.Member;
import com.kookmin.happyproject.core.model.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 팀 만들기와 참여의 실제 구현.  담당 : 몸통(공통) */
public class TeamLocalRepository implements TeamRepository {

    private final Context ctx;

    public TeamLocalRepository(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    @Override
    public long create(String name, long leaderUid, String dueDate, String template) {
        SQLiteDatabase db = HappyDb.get(ctx).getWritableDatabase();

        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("leaderUid", 0);          // 팀장은 나중에 투표로 뽑는다
        v.put("inviteCode", newCode());
        v.put("dueDate", dueDate);
        v.put("template", template);
        long teamId = db.insert("teams", null, v);

        join(teamId, leaderUid, "팀원");

        // 빈 판을 주지 않는다. 템플릿이 업무와 제출 칸을 함께 만들어 둔다
        String[] phases = Templates.phases(template);
        String[][] titles = Templates.slotTitles(template);
        int ord = 0;
        for (int i = 0; i < phases.length; i++) {
            for (String title : titles[i]) {
                ContentValues s = new ContentValues();
                s.put("teamId", teamId); s.put("phase", phases[i]);
                s.put("ord", ord++); s.put("title", title);
                s.put("link", ""); s.put("filledBy", 0);
                db.insert("slots", null, s);

                ContentValues t = new ContentValues();
                t.put("teamId", teamId); t.put("title", title); t.put("phase", phases[i]);
                t.put("estHours", 3 + (ord % 3)); t.put("assigneeUid", 0);
                t.put("dueDate", ""); t.put("status", "대기");
                db.insert("tasks", null, t);
            }
        }
        return teamId;
    }

    @Override
    public Team byCode(String inviteCode) {
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT teamId,name,leaderUid,inviteCode,dueDate,template FROM teams WHERE inviteCode=?",
                new String[]{inviteCode.toUpperCase()});
        Team t = read(c);
        c.close();
        return t;
    }

    @Override
    public void join(long teamId, long uid, String role) {
        ContentValues v = new ContentValues();
        v.put("teamId", teamId); v.put("uid", uid); v.put("role", role);
        v.put("roleName", ""); v.put("weeklyHours", 8); v.put("votedFor", 0);
        HappyDb.get(ctx).getWritableDatabase()
                .insertWithOnConflict("members", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    @Override
    public long myTeam(long uid) {
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT teamId FROM members WHERE uid=? LIMIT 1", new String[]{String.valueOf(uid)});
        long id = c.moveToFirst() ? c.getLong(0) : 0;
        c.close();
        return id;
    }

    @Override
    public Team team(long teamId) {
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT teamId,name,leaderUid,inviteCode,dueDate,template FROM teams WHERE teamId=?",
                new String[]{String.valueOf(teamId)});
        Team t = read(c);
        c.close();
        return t;
    }

    @Override
    public List<Member> members(long teamId) {
        List<Member> list = new ArrayList<>();
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT m.uid, u.name, u.color, m.role, m.roleName, m.weeklyHours, m.votedFor "
                        + "FROM members m JOIN users u ON u.uid=m.uid WHERE m.teamId=? ORDER BY m.uid",
                new String[]{String.valueOf(teamId)});
        while (c.moveToNext()) {
            Member m = new Member();
            m.uid = c.getLong(0); m.name = c.getString(1); m.color = c.getString(2);
            m.role = c.getString(3); m.roleName = c.getString(4);
            m.weeklyHours = c.getInt(5); m.votedFor = c.getLong(6);
            list.add(m);
        }
        c.close();
        return list;
    }

    private Team read(Cursor c) {
        if (!c.moveToFirst()) return null;
        Team t = new Team();
        t.teamId = c.getLong(0); t.name = c.getString(1); t.leaderUid = c.getLong(2);
        t.inviteCode = c.getString(3); t.dueDate = c.getString(4); t.template = c.getString(5);
        return t;
    }

    /** 헷갈리는 글자(0 O 1 I L)는 뺀 여섯 자리 */
    private String newCode() {
        String set = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        Random r = new Random();
        for (int i = 0; i < 6; i++) sb.append(set.charAt(r.nextInt(set.length())));
        return sb.toString();
    }
}
