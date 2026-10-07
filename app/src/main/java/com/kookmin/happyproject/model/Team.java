package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

public class Team {
    public String teamId;
    public String name;
    public String leaderUid;
    public String inviteCode;
    public Timestamp dueDate;
    public String template;

    public Team() {}
}
