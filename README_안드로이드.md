# 해피프로젝트 안드로이드 앱

국민대 모바일프로그래밍 2팀. 흩어진 팀플을 한 앱에 모은다.

## 지금 상태 : 뼈대

앱을 켜면 로그인 화면이 뜨고, 가입하면 팀을 만들고, 초대 코드로 팀원을 부르는 것까지 **실제로 된다**.
그 다음 다섯 화면(홈 · 일정 · 역할 · 문서 · 소식)은 **모양만 있고 안은 비어 있다.**

일부러 그렇게 두었다. 한 사람이 끝까지 만들어 버리면 나머지 네 사람이 고칠 자리가 없고,
만든 사람의 생각을 잘못 읽은 채로 작업하다 되돌리는 일이 생긴다.
그래서 **붙는 방식만 정해 두고, 그 안에서 무엇을 할지는 담당자가 정하도록** 비워 두었다.

## 어떻게 나뉘어 있나

```
core/model/     모두가 쓰는 모델          — 몸통만 고친다
core/data/      계약(인터페이스)과 DB 표   — 몸통만 고친다
core/data/fake/ 화면 확인용 가짜 자료      — 그대로 둔다
feature/auth/   로그인과 팀 흐름           — 몸통만 고친다
feature/home/       홈 담당
feature/schedule/   일정 담당
feature/role/       역할 담당
feature/doc/        문서 담당
feature/news/       소식 담당
```

화면은 DB 를 직접 보지 않는다. `core/data` 의 계약만 보고, 그 뒤에 뭐가 있는지는 모른다.
그래서 담당자끼리 같은 파일을 건드릴 일이 거의 없다.

자기 모듈을 다 만들면 `core/data/Repos.java` 에서 **자기 줄 하나만** 바꾼다.

```java
// 바꾸기 전 — 가짜 자료로 화면만 보인다
public static HomeRepository home(Context c) { return new FakeHomeRepository(); }
// 바꾼 뒤 — 진짜로 돈다
public static HomeRepository home(Context c) { return new HomeLocalRepository(c); }
```

## 먼저 읽을 것

| 문서 | 내용 |
|---|---|
| `docs/시작하기.md` | 환경 맞추기, AVD, 빌드 방법 |
| `docs/소유권표.md` | 누가 어느 파일을 맡는가, 깃 규칙 |
| `docs/모듈_계약/` | 화면마다 무엇을 만들어야 하는가 |

## 쓰는 기술
Java · SQLite(SQLiteOpenHelper) · Fragment · RecyclerView · BottomNavigationView.
수업에서 배운 것만 쓴다. Firebase 는 나중에 붙이되, 계약을 그대로 두면 화면은 고치지 않아도 된다.
