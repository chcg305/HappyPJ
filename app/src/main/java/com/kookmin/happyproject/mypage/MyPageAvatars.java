package com.kookmin.happyproject.mypage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.kookmin.happyproject.R;

import java.util.Random;

/**
 * 고를 수 있는 캐릭터 아바타 다섯 (남자 셋 · 여자 둘, 웹툰풍 · 상반신).  담당 : 망다흐바야르
 * 얼굴: DiceBear "Lorelei" by Lisa Wischofsky (CC0 1.0, https://www.dicebear.com/styles/lorelei/) —
 *   웃는 입 · 뜬 눈 · 검정/갈색 머리로 골랐다.
 * 옷(니트 · 셔츠 · 후드 · 가디건 · 블라우스) · 목 · 파스텔 바탕은 얼굴과 같은 선 굵기의 SVG 로 직접 그리고,
 *   얼굴의 퍼지는 목선은 잘라 목을 깃 속까지 곧게 이은 뒤 합쳐
 *   res/drawable-nodpi/mypage_avatar_1~5.png (384px) 로 넣었다. 바탕까지 그림에 들어 있다.
 * 고른 그림은 내 사진과 똑같이 profilePhotos/{uid} 한 곳에 올라가서 다른 팀원 휴대폰에서도 같은 그림으로 보인다.
 */
final class MyPageAvatars {

    private MyPageAvatars() {}

    private static final int[] IMAGES = {
            R.drawable.mypage_avatar_1,
            R.drawable.mypage_avatar_2,
            R.drawable.mypage_avatar_3,
            R.drawable.mypage_avatar_4,
            R.drawable.mypage_avatar_5
    };
    static final int[] NAMES = {
            R.string.mypage_avatar_1, R.string.mypage_avatar_2, R.string.mypage_avatar_3,
            R.string.mypage_avatar_4, R.string.mypage_avatar_5
    };

    static int count() { return IMAGES.length; }

    static int random() { return new Random().nextInt(IMAGES.length); }

    /** 정사각형 그림을 원하는 크기로. 화면에서는 동그랗게 잘라 보여 준다 */
    static Bitmap render(Context c, int i, int px) {
        Bitmap src = BitmapFactory.decodeResource(c.getResources(), IMAGES[i]);
        return Bitmap.createScaledBitmap(src, px, px, true);
    }
}
