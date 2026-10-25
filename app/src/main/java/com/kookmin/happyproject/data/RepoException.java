package com.kookmin.happyproject.data;

import androidx.annotation.StringRes;

/**
 * 저장소가 onError로 넘기는 예외. 사용자에게 보일 글은 strings.xml의 ID로만 들고 있다.
 * 저장소에는 Context가 없어 글을 직접 만들 수 없고, 글을 코드에 박아 두면 말투 규칙(마스터 6.2)을 한곳에서 고칠 수 없다.
 * 화면은 Ui.errorText(context, e) 로 글을 꺼낸다.
 */
public class RepoException extends Exception {

    @StringRes
    public final int messageRes;

    public RepoException(@StringRes int messageRes) {
        super("repo error " + messageRes);
        this.messageRes = messageRes;
    }
}
