package com.kookmin.happyproject.data;

import com.google.firebase.Timestamp;
import com.kookmin.happyproject.model.DelayRequest;
import com.kookmin.happyproject.model.Task;
import com.kookmin.happyproject.model.Team;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 읽기·쓰기는 전부 이 클래스를 통해서 한다. Fragment에서 직접 Firestore를 부르지 않는다.
 *
 * 지금은 google-services.json이 없어 실제 Firestore 호출 대신 더미 데이터를 콜백으로
 * 돌려준다. 호출하는 쪽(Fragment)의 모양은 실제 연동 후에도 그대로이므로,
 * google-services.json이 생기면 이 파일 안의 메서드 몸통만 실제 Firestore 쿼리로 바꾼다.
 */
public class FirestoreRepo {

    private static FirestoreRepo instance;

    public static FirestoreRepo get() {
        if (instance == null) {
            instance = new FirestoreRepo();
        }
        return instance;
    }

    private FirestoreRepo() {}

    public void loadTeam(String teamId, RepoCallback<Team> cb) {
        Team team = new Team();
        team.teamId = teamId;
        team.name = "팀2 해피 프로젝트";
        team.leaderUid = "demo-uid";
        team.inviteCode = "ABC123";
        team.dueDate = Timestamp.now();
        team.template = "기본";
        cb.onResult(team);
    }

    public void loadMyTasks(String teamId, String uid, RepoCallback<List<Task>> cb) {
        List<Task> tasks = new ArrayList<>();

        Task t1 = new Task();
        t1.taskId = "demo-task-1";
        t1.title = "설문 분석 결과 정리";
        t1.phase = "조사";
        t1.status = "진행";
        t1.estHours = 4;
        t1.dueDate = new Timestamp(new Date(System.currentTimeMillis() + 2L * 24 * 60 * 60 * 1000));
        tasks.add(t1);

        Task t2 = new Task();
        t2.taskId = "demo-task-2";
        t2.title = "발표 대본 초안";
        t2.phase = "발표";
        t2.status = "대기";
        t2.estHours = 3;
        t2.dueDate = new Timestamp(new Date(System.currentTimeMillis() + 5L * 24 * 60 * 60 * 1000));
        tasks.add(t2);

        cb.onResult(tasks);
    }

    public void loadDelayRequests(String teamId, RepoCallback<List<DelayRequest>> cb) {
        List<DelayRequest> requests = new ArrayList<>();

        DelayRequest r1 = new DelayRequest();
        r1.reqId = "demo-delay-1";
        r1.taskId = "demo-task-1";
        r1.requesterUid = "망다흐바야르";
        r1.oldDue = Timestamp.now();
        r1.newDue = new Timestamp(new Date(System.currentTimeMillis() + 3L * 24 * 60 * 60 * 1000));
        r1.reason = "다른 과목 시험과 겹쳐서 이틀만 늦추고 싶어요";
        requests.add(r1);

        cb.onResult(requests);
    }
}
