package com.kookmin.happyproject.core.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * 표를 만들고 고치는 일만 한다.  담당 : 몸통(공통)
 *
 * 여기에 조회나 저장 메서드를 늘리지 않는다.
 * 기능별 SQL 은 각 담당자가 자기 패키지의 LocalRepository 에 쓴다.
 * 표를 새로 만들거나 열을 더해야 하면 몸통 담당자에게 알리고 함께 고친다.
 */
public class HappyDb extends SQLiteOpenHelper {

    private static final String NAME = "happy.db";
    private static final int VERSION = 1;

    private static HappyDb instance;

    public static synchronized HappyDb get(Context c) {
        if (instance == null) instance = new HappyDb(c.getApplicationContext());
        return instance;
    }

    private HappyDb(Context c) { super(c, NAME, null, VERSION); }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE users ("
                + "uid INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, email TEXT UNIQUE,"
                + "password TEXT, color TEXT)");

        db.execSQL("CREATE TABLE teams ("
                + "teamId INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, leaderUid INTEGER,"
                + "inviteCode TEXT UNIQUE, dueDate TEXT, template TEXT)");

        db.execSQL("CREATE TABLE members ("
                + "teamId INTEGER, uid INTEGER, role TEXT, roleName TEXT,"
                + "weeklyHours INTEGER, votedFor INTEGER, PRIMARY KEY(teamId, uid))");

        db.execSQL("CREATE TABLE tasks ("
                + "taskId INTEGER PRIMARY KEY AUTOINCREMENT, teamId INTEGER, title TEXT,"
                + "phase TEXT, estHours INTEGER, assigneeUid INTEGER, dueDate TEXT, status TEXT)");

        db.execSQL("CREATE TABLE slots ("
                + "slotId INTEGER PRIMARY KEY AUTOINCREMENT, teamId INTEGER, phase TEXT,"
                + "ord INTEGER, title TEXT, link TEXT, filledBy INTEGER)");

        db.execSQL("CREATE TABLE time_slots ("
                + "teamId INTEGER, uid INTEGER, day INTEGER, hour INTEGER,"
                + "PRIMARY KEY(teamId, uid, day, hour))");

        db.execSQL("CREATE TABLE meetings ("
                + "teamId INTEGER PRIMARY KEY, day INTEGER, hour INTEGER)");

        db.execSQL("CREATE TABLE news ("
                + "newsId INTEGER PRIMARY KEY AUTOINCREMENT, teamId INTEGER, type TEXT,"
                + "title TEXT, body TEXT, createdAt TEXT)");

        db.execSQL("CREATE TABLE delays ("
                + "delayId INTEGER PRIMARY KEY AUTOINCREMENT, teamId INTEGER, taskId INTEGER,"
                + "uid INTEGER, newDate TEXT, reason TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 수업용 데모라 아직 올릴 판이 없다. 표를 바꾸면 VERSION 을 올리고 여기에 적는다
    }
}
