package com.kookmin.happyproject.legal;

import android.app.Dialog;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.TextAppearanceSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.kookmin.happyproject.R;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** 로그인 전에도 같은 약관을 읽도록 별도 Activity 대신 전체 화면 시트로 제공한다 (C-9). */
public class LegalSheet extends DialogFragment {
    public static final String TERMS = "terms", PRIVACY = "privacy", LICENSES = "licenses";
    private static final String TAG = "legalSheet";

    public static void open(FragmentManager manager, String kind) {
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        LegalSheet sheet = new LegalSheet();
        Bundle args = new Bundle(); args.putString("kind", kind); sheet.setArguments(args);
        sheet.show(manager, TAG);
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state); setStyle(STYLE_NO_TITLE, 0);
    }
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        return inflater.inflate(R.layout.sheet_legal, parent, false);
    }
    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        String kind = getArguments() == null ? TERMS : getArguments().getString("kind", TERMS);
        int raw = PRIVACY.equals(kind) ? R.raw.legal_privacy : LICENSES.equals(kind) ? R.raw.legal_licenses : R.raw.legal_terms;
        int title = PRIVACY.equals(kind) ? R.string.account_privacy : LICENSES.equals(kind) ? R.string.account_licenses : R.string.account_terms;
        ((TextView) view.findViewById(R.id.tvLegalTitle)).setText(title);
        view.findViewById(R.id.btnLegalClose).setOnClickListener(v -> dismiss());
        TextView body = view.findViewById(R.id.tvLegalBody);
        SpannableStringBuilder text = new SpannableStringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(getResources().openRawResource(raw), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.replace("{OPERATOR}", getString(R.string.legal_operator))
                        .replace("{CONTACT_EMAIL}", getString(R.string.legal_contact_email))
                        .replace("{EFFECTIVE_DATE}", getString(R.string.legal_effective_date));
                boolean heading = line.startsWith("# ");
                int start = text.length();
                text.append(heading ? line.substring(2) : line).append('\n');
                if (heading) text.setSpan(new TextAppearanceSpan(requireContext(), R.style.Text_Section),
                        start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            body.setText(text);
        } catch (Exception e) { body.setText(R.string.account_legal_error); }
    }
    @Override public void onStart() {
        super.onStart();
        Dialog dialog = getDialog(); Window window = dialog == null ? null : dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setBackgroundDrawableResource(R.color.surface);
        }
    }
}
