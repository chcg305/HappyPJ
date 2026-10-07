package com.kookmin.happyproject.model;

import com.google.firebase.Timestamp;

public class MeetingPoll {
    public String pollId;
    public String title;
    public Timestamp from;
    public Timestamp to;
    public int minutes;
    public String confirmedSlot;

    public MeetingPoll() {}
}
