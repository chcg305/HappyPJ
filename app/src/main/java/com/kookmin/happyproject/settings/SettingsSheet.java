package com.kookmin.happyproject.settings;

import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;
import android.widget.Toast;
import com.kookmin.happyproject.legal.LegalSheet;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.kookmin.happyproject.R;
import com.kookmin.happyproject.auth.LoginActivity;
import com.kookmin.happyproject.data.CurrentProject;
import com.kookmin.happyproject.data.FirestoreRepo;

/**
 * 앱 설정 시트 (11/16 스프린트 리뷰).  담당 : UI(강상준)
 * 다섯 탭 오른쪽 위 톱니로 연다. 화면 모드 · 내 계정(이메일 · 로그아웃).
 * 프로젝트마다 다른 설정(알림 받기 · 나가기)은 여기가 아니라 home/ProjectSettingsActivity 에 있다.
 *
 * 화면 모드를 바꾸면 몸통 화면이 다시 만들어지는데, 그때 시트가 사라지지 않고 고른 값이 보이도록
 * 다른 시트들처럼 BottomSheetDialog 를 직접 띄우지 않고 FragmentManager 가 되살리는 DialogFragment 로 만들었다.
 */
public class SettingsSheet extends BottomSheetDialogFragment {

    public static final String TAG = "appSettings";

    private TextView[] modeChips;
    private static final String[] MODES = {AppSettings.MODE_LIGHT, AppSettings.MODE_DARK, AppSettings.MODE_SYSTEM};
    private AlertDialog logoutDialog;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_app_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        modeChips = new TextView[]{
                view.findViewById(R.id.tvModeLight),
                view.findViewById(R.id.tvModeDark),
                view.findViewById(R.id.tvModeSystem)
        };
        for (int i = 0; i < modeChips.length; i++) {
            final String mode = MODES[i];
            modeChips[i].setOnClickListener(v -> pickMode(mode));
        }
        showMode();

        String email = FirestoreRepo.get().currentEmail();
        TextView tvEmail = view.findViewById(R.id.tvAccountEmail);
        tvEmail.setText(email.isEmpty() ? getString(R.string.app_settings_email_unknown) : email);
        view.findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());
        view.findViewById(R.id.btnDeleteAccount).setOnClickListener(v -> AccountDeleteFlow.show(getParentFragmentManager()));
        view.findViewById(R.id.btnSettingsTerms).setOnClickListener(v -> LegalSheet.open(getParentFragmentManager(), LegalSheet.TERMS));
        view.findViewById(R.id.btnSettingsPrivacy).setOnClickListener(v -> LegalSheet.open(getParentFragmentManager(), LegalSheet.PRIVACY));
        view.findViewById(R.id.btnSettingsLicenses).setOnClickListener(v -> LegalSheet.open(getParentFragmentManager(), LegalSheet.LICENSES));
        view.findViewById(R.id.btnSettingsContact).setOnClickListener(v -> contact());
        String version;
        try {
            version = requireContext().getPackageManager().getPackageInfo(requireContext().getPackageName(), 0).versionName;
            if (version == null) version = getString(R.string.account_version_unknown);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { version = getString(R.string.account_version_unknown); }
        ((TextView) view.findViewById(R.id.tvAppVersion)).setText(getString(R.string.account_version, version));

        // 마이페이지 (담당 : 망다흐바야르). 설정 시트를 닫고 전체 화면으로 연다
        view.findViewById(R.id.rowMyPage).setOnClickListener(v -> {
            androidx.fragment.app.FragmentManager fm = getParentFragmentManager();
            dismiss();
            com.kookmin.happyproject.mypage.MyPageSheet.show(fm);
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        // 줄이 적어 반쯤 접힌 상태가 필요 없다. 가로 화면에서도 로그아웃 줄까지 한 번에 보이게 다 편다
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) getDialog()).getBehavior();
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Override
    public void onDestroyView() {
        // 화면이 다시 만들어질 때 확인 창이 옛 화면에 매달려 새지 않게 닫는다
        if (logoutDialog != null) { logoutDialog.dismiss(); logoutDialog = null; }
        modeChips = null;
        super.onDestroyView();
    }

    // ───────────────────────── 화면 모드 ─────────────────────────

    private void pickMode(String mode) {
        if (mode.equals(AppSettings.screenMode(requireContext()))) return;
        // 저장이 먼저다. 적용하면 화면이 다시 만들어질 수 있고, 되살아난 시트는 저장된 값을 읽어 칩을 칠한다
        AppSettings.setScreenMode(requireContext(), mode);
        // 밝기가 그대로면(예: 밝은 휴대폰에서 시스템 따름 → 밝게) 화면이 다시 만들어지지 않으므로 칩은 여기서도 바꾼다
        if (modeChips != null) showMode();
    }

    private void showMode() {
        String now = AppSettings.screenMode(requireContext());
        for (int i = 0; i < modeChips.length; i++) {
            boolean on = MODES[i].equals(now);
            modeChips[i].setSelected(on);
            // 고른 칩을 색만으로 알리지 않는다 — 화면 낭독기에는 "선택됨"으로 읽힌다
            modeChips[i].setContentDescription(on
                    ? getString(R.string.app_settings_mode_selected, modeChips[i].getText())
                    : null);
        }
    }


    // ───────────────────────── 내 계정 ─────────────────────────

    private void confirmLogout() {
        if (logoutDialog != null && logoutDialog.isShowing()) return;
        logoutDialog = new AlertDialog.Builder(requireContext())
                .setMessage(R.string.app_settings_logout_confirm)
                .setNegativeButton(R.string.settings_leave_cancel, null)
                .setPositiveButton(R.string.app_settings_logout, (d, w) -> logout())
                .create();
        logoutDialog.show();
    }

    private void contact() {
        String address = getString(R.string.legal_contact_email);
        Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address)
                + "?subject=" + Uri.encode(getString(R.string.account_contact_subject))));
        try { startActivity(intent); }
        catch (ActivityNotFoundException e) {
            ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.account_contact), address));
            Toast.makeText(requireContext(), getString(R.string.account_contact_copied, address), Toast.LENGTH_LONG).show();
        }
    }

    private void logout() {
        if (!isAdded()) return;
        FirestoreRepo.get().signOut();
        // 다음에 다른 계정으로 들어왔을 때 앞 사람이 보던 프로젝트가 잠깐이라도 열리지 않게 비운다.
        // 화면 모드와 팀별 알림 끄기(HomePrefs)는 기기 설정이라 남긴다
        CurrentProject.set(requireContext(), "");
        // 몸통이 로그인 화면으로 보낼 때와 같은 플래그 — 뒤로 가기로 로그인 전 화면에 돌아오지 못하게 한다
        Intent i = new Intent(requireContext(), LoginActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        requireActivity().finish();
    }
}
