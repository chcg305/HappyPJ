package com.kookmin.happyproject.data;

/**
 * listen… 메서드가 돌려준다. 화면의 onStop()에서 반드시 remove()를 부른다.
 *
 * Firestore의 ListenerRegistration을 화면에 그대로 드러내지 않으려고 따로 둔다.
 * 실제 연동 때는 ListenerRegistration을 감싸 remove()만 넘겨주면 되므로 화면 코드는 그대로다.
 */
public interface Subscription {
    void remove();
}
