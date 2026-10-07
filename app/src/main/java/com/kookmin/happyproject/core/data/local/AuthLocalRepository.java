package com.kookmin.happyproject.core.data.local;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.kookmin.happyproject.core.data.AuthRepository;
import com.kookmin.happyproject.core.data.HappyDb;
import com.kookmin.happyproject.core.data.Session;
import com.kookmin.happyproject.core.model.User;

/** 가입과 로그인의 실제 구현.  담당 : 몸통(공통) */
public class AuthLocalRepository implements AuthRepository {

    private static final String[] COLORS = {
            "#4B5CF2", "#1E9E6A", "#E8851A", "#7C4DFF", "#D93025"};

    private final Context ctx;

    public AuthLocalRepository(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    @Override
    public long signUp(String name, String email, String password) {
        SQLiteDatabase db = HappyDb.get(ctx).getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("email", email);
        v.put("password", password);
        v.put("color", COLORS[Math.abs(email.hashCode()) % COLORS.length]);
        try {
            return db.insertOrThrow("users", null, v);
        } catch (Exception e) {
            return -1;          // 이미 있는 이메일
        }
    }

    @Override
    public long login(String email, String password) {
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT uid FROM users WHERE email=? AND password=?", new String[]{email, password});
        long uid = c.moveToFirst() ? c.getLong(0) : -1;
        c.close();
        return uid;
    }

    @Override
    public User currentUser() {
        long uid = Session.uid(ctx);
        if (uid <= 0) return null;
        Cursor c = HappyDb.get(ctx).getReadableDatabase().rawQuery(
                "SELECT uid,name,email,color FROM users WHERE uid=?",
                new String[]{String.valueOf(uid)});
        User u = null;
        if (c.moveToFirst()) {
            u = new User();
            u.uid = c.getLong(0); u.name = c.getString(1);
            u.email = c.getString(2); u.color = c.getString(3);
        }
        c.close();
        return u;
    }
}
