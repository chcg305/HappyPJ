package com.kookmin.happyproject.role;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.LayoutRes;
import androidx.annotation.StringRes;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import com.kookmin.happyproject.R;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;
import com.kookmin.happyproject.model.Member;
import com.kookmin.happyproject.ui.Ui;

/**
 * 업무량 · 진행 · 팀장 세그가 함께 쓰는 틀.  담당 : 아이게림
 * 네 가지 상태(정상 · 빈 · 불러오는 중 · 오류, 스펙 3.2)와 "프로젝트 없음"(E-19)을 세 화면이 똑같이 다루도록 한곳에 모았다.
 * 레이아웃은 svTab · progressTab · llErrorTab · tvErrorTab · btnRetryTab 을 가져야 한다.
 */
abstract class RoleTabView implements RoleFragment.Tab {

    protected final Fragment fragment;
    protected final View root;
    protected final NestedScrollView svTab;
    private final View progress, llError;
    private final TextView tvError;
    private final View btnRetry;

    protected String teamId = "";
    // 처음 한 번만 ProgressBar 를 보인다. 다시 읽을 때마다 화면이 깜빡이지 않게
    private boolean loadedOnce;

    RoleTabView(Fragment fragment, ViewGroup parent, @LayoutRes int layout) {
        this.fragment = fragment;
        root = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        parent.addView(root);
        svTab = root.findViewById(R.id.svTab);
        progress = root.findViewById(R.id.progressTab);
        llError = root.findViewById(R.id.llErrorTab);
        tvError = root.findViewById(R.id.tvErrorTab);
        btnRetry = root.findViewById(R.id.btnRetryTab);
        btnRetry.setOnClickListener(v -> load());
    }

    @Override
    public final void load() {
        if (!alive()) return;
        teamId = CurrentProject.get(ctx());
        if (teamId.isEmpty()) {          // E-19 — 저장소를 부르지 않는다
            showError(R.string.role_no_project, false);
            return;
        }
        if (!loadedOnce) showLoading();
        fetch();
    }

    /** 저장소에서 읽고, 다 읽으면 showContent() · 실패하면 showError() 를 부른다 */
    protected abstract void fetch();

    protected boolean alive() {
        return fragment.isAdded();
    }

    protected Context ctx() {
        return fragment.requireContext();
    }

    protected String myUid() {
        return FirestoreRepo.get().currentUid();
    }

    protected void showLoading() {
        progress.setVisibility(View.VISIBLE);
        svTab.setVisibility(View.GONE);
        llError.setVisibility(View.GONE);
    }

    protected void showContent() {
        loadedOnce = true;
        progress.setVisibility(View.GONE);
        svTab.setVisibility(View.VISIBLE);
        llError.setVisibility(View.GONE);
    }

    protected void showError(@StringRes int message, boolean canRetry) {
        progress.setVisibility(View.GONE);
        svTab.setVisibility(View.GONE);
        llError.setVisibility(View.VISIBLE);
        tvError.setText(message);
        btnRetry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
    }

    /** 저장소가 알려 준 이유를 띄운다. e.getMessage() 는 보이지 않는다 (스펙 3.2 오류 글 규칙) */
    protected void toastError(Exception e) {
        if (alive()) Toast.makeText(ctx(), Ui.errorText(ctx(), e), Toast.LENGTH_SHORT).show();
    }

    // ───────────────────────── 부품 ─────────────────────────

    /** "이름 · 역할 이름" — roleName 이 비면 이름만 (F-14, F-42) */
    protected String nameWithRole(Member m) {
        String name = m.name == null ? "" : m.name;
        if (m.roleName == null || m.roleName.isEmpty()) return name;
        return ctx().getString(R.string.role_name_with_role, name, m.roleName);
    }

    /** 나면 뒤에 "(나)" (F-34, F-42) */
    protected String markMe(Member m, String text) {
        return m.uid != null && m.uid.equals(myUid()) ? ctx().getString(R.string.role_name_me, text) : text;
    }

    /** 막대 한 칸의 비율. 그래프 라이브러리 없이 layout_weight 로 그린다 (마스터 7절) */
    protected static void weight(View v, float w) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        lp.weight = w;
        v.setLayoutParams(lp);
    }
}
